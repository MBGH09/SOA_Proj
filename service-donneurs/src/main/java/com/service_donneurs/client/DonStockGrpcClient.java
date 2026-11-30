package com.service_donneurs.client;

import java.net.URI;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import jakarta.annotation.PreDestroy;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.service_donneurs.config.BloodRulesProperties;
import com.service_donneurs.model.Centre;
import com.service_donneurs.model.Don;
import com.service_donneurs.model.Donneur;

import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import tn.iit.blood.donstock.v1.DelivrerCertificatRequest;
import tn.iit.blood.donstock.v1.DelivrerCertificatResponse;
import tn.iit.blood.donstock.v1.DonStockServiceGrpc;
import tn.iit.blood.donstock.v1.EnregistrerPrelevementRequest;
import tn.iit.blood.donstock.v1.EnregistrerPrelevementResponse;
import tn.iit.blood.donstock.v1.GroupeSanguin;

@Component
public class DonStockGrpcClient {

    private static final Logger log = LoggerFactory.getLogger(DonStockGrpcClient.class);

    private final BloodRulesProperties rules;
    private final ManagedChannel channel;
    private final DonStockServiceGrpc.DonStockServiceBlockingStub blockingStub;
    private final CircuitBreaker circuitBreaker;

    @Autowired
    public DonStockGrpcClient(BloodRulesProperties rules) {
        this(rules, createChannel(rules.getDonStockGrpcTarget()));
    }

    public DonStockGrpcClient(BloodRulesProperties rules, ManagedChannel channel) {
        if (rules.getGrpcDeadlineMs() <= 0) {
            throw new IllegalArgumentException("GRPC_DEADLINE_MS must be greater than zero");
        }
        this.rules = rules;
        this.channel = channel;
        this.blockingStub = DonStockServiceGrpc.newBlockingStub(channel);
        this.circuitBreaker = CircuitBreaker.of(
                "don-stock",
                CircuitBreakerConfig.custom()
                        .slidingWindowType(CircuitBreakerConfig.SlidingWindowType.COUNT_BASED)
                        .slidingWindowSize(5)
                        .minimumNumberOfCalls(3)
                        .failureRateThreshold(50)
                        .waitDurationInOpenState(Duration.ofSeconds(30))
                        .recordException(DonStockGrpcClient::isTransientFailure)
                        .ignoreException(exception -> !isTransientFailure(exception))
                        .build());
    }

    public Optional<EnregistrerPrelevementResponse> enregistrerPrelevement(
            Don don,
            LocalDate datePrelevement,
            int volumeMl) {

        Donneur donneur = don.getDonneur();
        EnregistrerPrelevementRequest request = EnregistrerPrelevementRequest.newBuilder()
                .setDonId(don.getId().toString())
                .setDonneurId(donneur.getId().toString())
                .setCentreId(resolveCentreId(don.getCentre()))
                .setGroupeSanguin(resolveGroupeSanguin(donneur.getGroupeSanguin()))
                .setVolumeMl(volumeMl)
                .setDatePrelevement(datePrelevement.toString())
                .build();

        return invoke(
                "EnregistrerPrelevement",
                don.getId(),
                () -> blockingStub
                        .withDeadlineAfter(rules.getGrpcDeadlineMs(), TimeUnit.MILLISECONDS)
                        .enregistrerPrelevement(request));
    }

    public Optional<DelivrerCertificatResponse> delivrerCertificat(
            Don don,
            LocalDate dateDon) {

        DelivrerCertificatRequest request = DelivrerCertificatRequest.newBuilder()
                .setDonId(don.getId().toString())
                .setNumeroDonNational(don.getNumeroDonNational())
                .setDonneurRef(don.getDonneur().getId().toString())
                .setCentreId(resolveCentreId(don.getCentre()))
                .setDateDon(dateDon.toString())
                .build();

        return invoke(
                "DelivrerCertificat",
                don.getId(),
                () -> blockingStub
                        .withDeadlineAfter(rules.getGrpcDeadlineMs(), TimeUnit.MILLISECONDS)
                        .delivrerCertificat(request));
    }

    @PreDestroy
    public void shutdown() {
        channel.shutdown();
        try {
            if (!channel.awaitTermination(5, TimeUnit.SECONDS)) {
                channel.shutdownNow();
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            channel.shutdownNow();
        }
    }

    private <T> Optional<T> invoke(String operation, Long donId, Supplier<T> call) {
        try {
            return Optional.of(circuitBreaker.executeSupplier(call));
        } catch (CallNotPermittedException exception) {
            log.warn("Don & Stock circuit breaker is open for {} (don {})", operation, donId);
            return Optional.empty();
        } catch (StatusRuntimeException exception) {
            if (!isTransientFailure(exception)) {
                throw exception;
            }
            log.warn(
                    "Don & Stock {} failed temporarily for don {}: {}",
                    operation,
                    donId,
                    exception.getStatus().getCode());
            return Optional.empty();
        }
    }

    private String resolveCentreId(Centre centre) {
        String centreId = rules.getDonStockCentreIds().get(centre.getNom());
        if (centreId == null || centreId.isBlank()) {
            throw new IllegalStateException(
                    "No Don & Stock location mapping configured for centre " + centre.getNom());
        }
        return centreId;
    }

    private GroupeSanguin resolveGroupeSanguin(String groupeSanguin) {
        try {
            GroupeSanguin group = GroupeSanguin.valueOf(groupeSanguin);
            if (group == GroupeSanguin.GROUPE_SANGUIN_UNSPECIFIED) {
                throw new IllegalArgumentException("Unspecified blood group");
            }
            return group;
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException(
                    "Unsupported blood group for Don & Stock: " + groupeSanguin,
                    exception);
        }
    }

    private static boolean isTransientFailure(Throwable exception) {
        if (!(exception instanceof StatusRuntimeException statusException)) {
            return false;
        }
        Status.Code code = statusException.getStatus().getCode();
        return code == Status.Code.UNAVAILABLE || code == Status.Code.DEADLINE_EXCEEDED;
    }

    private static ManagedChannel createChannel(String configuredTarget) {
        if (configuredTarget == null || configuredTarget.isBlank()) {
            throw new IllegalArgumentException("DON_STOCK_GRPC_TARGET must not be blank");
        }

        String target = configuredTarget.trim();
        if (target.startsWith("static://")) {
            target = target.substring("static://".length());
        }
        if (target.startsWith("dns:///")) {
            return ManagedChannelBuilder.forTarget(target).usePlaintext().build();
        }

        URI endpoint = URI.create(target.contains("://") ? target : "grpc://" + target);
        if (endpoint.getHost() == null || endpoint.getPort() < 1) {
            throw new IllegalArgumentException(
                    "DON_STOCK_GRPC_TARGET must include a host and port");
        }
        return ManagedChannelBuilder
                .forAddress(endpoint.getHost(), endpoint.getPort())
                .usePlaintext()
                .build();
    }
}

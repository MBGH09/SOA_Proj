package com.service_donneurs.client;

import java.time.LocalDate;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.service_donneurs.config.BloodRulesProperties;
import com.service_donneurs.model.Centre;
import com.service_donneurs.model.Don;
import com.service_donneurs.model.Donneur;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import tn.iit.blood.donstock.v1.DelivrerCertificatRequest;
import tn.iit.blood.donstock.v1.DelivrerCertificatResponse;
import tn.iit.blood.donstock.v1.DonStockServiceGrpc;
import tn.iit.blood.donstock.v1.EnregistrerPrelevementRequest;
import tn.iit.blood.donstock.v1.EnregistrerPrelevementResponse;
import tn.iit.blood.donstock.v1.GroupeSanguin;

import jakarta.annotation.PreDestroy;

@Component
public class DonStockGrpcClient {

    private static final Logger log = LoggerFactory.getLogger(DonStockGrpcClient.class);

    private final ManagedChannel channel;
    private final DonStockServiceGrpc.DonStockServiceBlockingStub blockingStub;
    private final int deadlineMs;

    public DonStockGrpcClient(BloodRulesProperties properties) {
        this.deadlineMs = properties.getGrpcDeadlineMs();
        if (deadlineMs <= 0) {
            throw new IllegalArgumentException("blood.grpc-deadline-ms must be positive");
        }

        String target = properties.getDonStockGrpcTarget();
        if (target == null || target.isBlank()) {
            throw new IllegalArgumentException("blood.don-stock-grpc-target must not be blank");
        }

        this.channel = ManagedChannelBuilder
                .forTarget(toResolverTarget(target))
                .usePlaintext()
                .build();
        this.blockingStub = DonStockServiceGrpc.newBlockingStub(channel);
    }

    @CircuitBreaker(name = "donStock", fallbackMethod = "prelevementFallback")
    public Optional<EnregistrerPrelevementResponse> enregistrerPrelevement(
            Don don,
            LocalDate datePrelevement,
            int volumeMl) {
        Don donation = Objects.requireNonNull(don, "don must not be null");
        Donneur donor = Objects.requireNonNull(donation.getDonneur(), "don.donneur must not be null");
        Centre centre = Objects.requireNonNull(donation.getCentre(), "don.centre must not be null");
        EnregistrerPrelevementRequest request = EnregistrerPrelevementRequest.newBuilder()
                .setDonId(requiredId(donation.getId(), "don.id"))
                .setDonneurId(requiredId(donor.getId(), "don.donneur.id"))
                .setCentreId(requiredId(centre.getId(), "don.centre.id"))
                .setGroupeSanguin(toProtoGroup(donor.getGroupeSanguin()))
                .setVolumeMl(volumeMl)
                .setDatePrelevement(requiredDate(datePrelevement))
                .build();

        EnregistrerPrelevementResponse response = invokeDonStock(
                () -> blockingStub
                        .withDeadlineAfter(deadlineMs, TimeUnit.MILLISECONDS)
                        .enregistrerPrelevement(request));
        return Optional.of(response);
    }

    @CircuitBreaker(name = "donStock", fallbackMethod = "certificatFallback")
    public Optional<DelivrerCertificatResponse> delivrerCertificat(
            Don don,
            LocalDate dateDon) {
        Don donation = Objects.requireNonNull(don, "don must not be null");
        Donneur donor = Objects.requireNonNull(donation.getDonneur(), "don.donneur must not be null");
        Centre centre = Objects.requireNonNull(donation.getCentre(), "don.centre must not be null");
        DelivrerCertificatRequest request = DelivrerCertificatRequest.newBuilder()
                .setDonId(requiredId(donation.getId(), "don.id"))
                .setNumeroDonNational(requiredText(donation.getNumeroDonNational(), "don.numeroDonNational"))
                .setDonneurRef(requiredId(donor.getId(), "don.donneur.id"))
                .setCentreId(requiredId(centre.getId(), "don.centre.id"))
                .setDateDon(requiredDate(dateDon))
                .build();

        DelivrerCertificatResponse response = invokeDonStock(
                () -> blockingStub
                        .withDeadlineAfter(deadlineMs, TimeUnit.MILLISECONDS)
                        .delivrerCertificat(request));
        return Optional.of(response);
    }

    @PreDestroy
    public void closeChannel() {
        channel.shutdown();
    }

    private Optional<EnregistrerPrelevementResponse> prelevementFallback(
            Don don,
            LocalDate datePrelevement,
            int volumeMl,
            Throwable cause) {
        return unavailable("EnregistrerPrelevement", cause);
    }

    private Optional<DelivrerCertificatResponse> certificatFallback(
            Don don,
            LocalDate dateDon,
            Throwable cause) {
        return unavailable("DelivrerCertificat", cause);
    }

    private <T> Optional<T> unavailable(String operation, Throwable cause) {
        if (cause instanceof DonStockUnavailableException
                || cause instanceof CallNotPermittedException) {
            log.warn("Don & Stock gRPC {} unavailable; synchronization will be retried", operation, cause);
            return Optional.empty();
        }
        if (cause instanceof RuntimeException runtimeException) {
            throw runtimeException;
        }
        if (cause instanceof Error error) {
            throw error;
        }
        throw new IllegalStateException("Don & Stock gRPC call failed", cause);
    }

    private <T> T invokeDonStock(java.util.function.Supplier<T> call) {
        try {
            return call.get();
        } catch (StatusRuntimeException exception) {
            Status.Code code = exception.getStatus().getCode();
            if (code == Status.Code.UNAVAILABLE || code == Status.Code.DEADLINE_EXCEEDED) {
                throw new DonStockUnavailableException(exception);
            }
            throw exception;
        }
    }

    private static String toResolverTarget(String target) {
        if (target.startsWith("static://")) {
            return "dns:///" + target.substring("static://".length());
        }
        return target;
    }

    private static String requiredId(Long id, String name) {
        if (id == null) {
            throw new IllegalArgumentException(name + " must not be null");
        }
        return id.toString();
    }

    private static String requiredText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
        return value;
    }

    private static String requiredDate(LocalDate date) {
        if (date == null) {
            throw new IllegalArgumentException("donation date must not be null");
        }
        return date.toString();
    }

    private static GroupeSanguin toProtoGroup(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("donneur.groupeSanguin must not be blank");
        }
        try {
            GroupeSanguin group = GroupeSanguin.valueOf(value.trim());
            if (group == GroupeSanguin.GROUPE_SANGUIN_UNSPECIFIED
                    || group == GroupeSanguin.UNRECOGNIZED) {
                throw new IllegalArgumentException("Unsupported blood group: " + value);
            }
            return group;
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Unsupported blood group: " + value, exception);
        }
    }

    private static final class DonStockUnavailableException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        private DonStockUnavailableException(Throwable cause) {
            super("Don & Stock gRPC service is unavailable", cause);
        }
    }
}

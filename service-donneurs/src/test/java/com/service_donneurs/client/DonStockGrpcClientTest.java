package com.service_donneurs.client;

import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import com.service_donneurs.config.BloodRulesProperties;
import com.service_donneurs.model.Centre;
import com.service_donneurs.model.Don;
import com.service_donneurs.model.Donneur;
import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.Status;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import tn.iit.blood.donstock.v1.DelivrerCertificatRequest;
import tn.iit.blood.donstock.v1.DelivrerCertificatResponse;
import tn.iit.blood.donstock.v1.DonStockServiceGrpc;
import tn.iit.blood.donstock.v1.EnregistrerPrelevementRequest;
import tn.iit.blood.donstock.v1.EnregistrerPrelevementResponse;
import tn.iit.blood.donstock.v1.GroupeSanguin;

import static org.assertj.core.api.Assertions.assertThat;

class DonStockGrpcClientTest {

    private final TestDonStockService remoteService = new TestDonStockService();
    private Server server;
    private ManagedChannel channel;
    private DonStockGrpcClient client;
    private Don don;

    @BeforeEach
    void setUp() throws Exception {
        String serverName = InProcessServerBuilder.generateName();
        server = InProcessServerBuilder.forName(serverName)
                .directExecutor()
                .addService(remoteService)
                .build()
                .start();
        channel = InProcessChannelBuilder.forName(serverName)
                .directExecutor()
                .build();

        BloodRulesProperties rules = new BloodRulesProperties();
        rules.setGrpcDeadlineMs(1000);
        rules.setDonStockCentreIds(Map.of("CNTS Tunis", "lieu-cnts-tunis"));
        client = new DonStockGrpcClient(rules, channel);

        Donneur donneur = new Donneur();
        donneur.setId(42L);
        donneur.setGroupeSanguin("A_POS");
        don = new Don();
        don.setId(5L);
        don.setDonneur(donneur);
        don.setCentre(new Centre());
        don.getCentre().setNom("CNTS Tunis");
        don.setNumeroDonNational("ND-5");
    }

    @AfterEach
    void tearDown() throws Exception {
        if (client != null) {
            client.shutdown();
        }
        if (server != null) {
            server.shutdownNow();
            server.awaitTermination(5, TimeUnit.SECONDS);
        }
    }

    @Test
    void prelevementRequestUsesContractIdsAndConfiguredCentreMapping() {
        Optional<EnregistrerPrelevementResponse> response =
                client.enregistrerPrelevement(don, LocalDate.of(2026, 3, 5), 450);

        assertThat(response).isPresent();
        assertThat(response.orElseThrow().getNumeroDonNational()).isEqualTo("ND-5");
        assertThat(remoteService.prelevementRequest.getDonId()).isEqualTo("5");
        assertThat(remoteService.prelevementRequest.getDonneurId()).isEqualTo("42");
        assertThat(remoteService.prelevementRequest.getCentreId()).isEqualTo("lieu-cnts-tunis");
        assertThat(remoteService.prelevementRequest.getGroupeSanguin()).isEqualTo(GroupeSanguin.A_POS);
        assertThat(remoteService.prelevementRequest.getVolumeMl()).isEqualTo(450);
        assertThat(remoteService.prelevementRequest.getDatePrelevement()).isEqualTo("2026-03-05");
    }

    @Test
    void certificateRequestContainsOnlyDonorReferenceAndDonationData() {
        Optional<DelivrerCertificatResponse> response =
                client.delivrerCertificat(don, LocalDate.of(2026, 3, 5));

        assertThat(response).isPresent();
        assertThat(response.orElseThrow().getNumeroCertificat()).isEqualTo("CERT-5");
        assertThat(remoteService.certificatRequest.getDonId()).isEqualTo("5");
        assertThat(remoteService.certificatRequest.getNumeroDonNational()).isEqualTo("ND-5");
        assertThat(remoteService.certificatRequest.getDonneurRef()).isEqualTo("42");
        assertThat(remoteService.certificatRequest.getCentreId()).isEqualTo("lieu-cnts-tunis");
        assertThat(remoteService.certificatRequest.getDateDon()).isEqualTo("2026-03-05");
    }

    @Test
    void unavailableCallsRemainPendingAndOpenTheCircuitAfterRepeatedFailures() {
        remoteService.failure = Status.UNAVAILABLE;

        for (int attempt = 0; attempt < 4; attempt++) {
            assertThat(client.enregistrerPrelevement(
                    don, LocalDate.of(2026, 3, 5), 450)).isEmpty();
        }

        assertThat(remoteService.prelevementCalls.get()).isEqualTo(3);
    }

    private static class TestDonStockService extends DonStockServiceGrpc.DonStockServiceImplBase {

        private final AtomicInteger prelevementCalls = new AtomicInteger();
        private volatile Status failure;
        private volatile EnregistrerPrelevementRequest prelevementRequest;
        private volatile DelivrerCertificatRequest certificatRequest;

        @Override
        public void enregistrerPrelevement(
                EnregistrerPrelevementRequest request,
                StreamObserver<EnregistrerPrelevementResponse> observer) {
            prelevementCalls.incrementAndGet();
            if (failure != null) {
                observer.onError(failure.asRuntimeException());
                return;
            }
            prelevementRequest = request;
            observer.onNext(EnregistrerPrelevementResponse.newBuilder()
                    .setNumeroDonNational("ND-5")
                    .setStatut("QUALIFIE")
                    .build());
            observer.onCompleted();
        }

        @Override
        public void delivrerCertificat(
                DelivrerCertificatRequest request,
                StreamObserver<DelivrerCertificatResponse> observer) {
            certificatRequest = request;
            observer.onNext(DelivrerCertificatResponse.newBuilder()
                    .setNumeroCertificat("CERT-5")
                    .setDateEmission("2026-03-05")
                    .setStatut("VALIDE")
                    .build());
            observer.onCompleted();
        }
    }
}

package com.service_donneurs.client;

import java.time.LocalDate;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.service_donneurs.config.BloodRulesProperties;
import com.service_donneurs.model.Centre;
import com.service_donneurs.model.Don;
import com.service_donneurs.model.Donneur;

import io.grpc.Server;
import io.grpc.ServerBuilder;
import io.grpc.stub.StreamObserver;
import tn.iit.blood.donstock.v1.DelivrerCertificatRequest;
import tn.iit.blood.donstock.v1.DelivrerCertificatResponse;
import tn.iit.blood.donstock.v1.DonStockServiceGrpc;
import tn.iit.blood.donstock.v1.EnregistrerPrelevementRequest;
import tn.iit.blood.donstock.v1.EnregistrerPrelevementResponse;
import tn.iit.blood.donstock.v1.GroupeSanguin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DonStockGrpcClientTest {

    private final AtomicReference<EnregistrerPrelevementRequest> collectionRequest =
            new AtomicReference<>();
    private final AtomicReference<DelivrerCertificatRequest> certificateRequest =
            new AtomicReference<>();
    private Server server;
    private DonStockGrpcClient client;

    @BeforeEach
    void setUp() throws Exception {
        server = ServerBuilder.forPort(0)
                .addService(new DonStockServiceGrpc.DonStockServiceImplBase() {
                    @Override
                    public void enregistrerPrelevement(
                            EnregistrerPrelevementRequest request,
                            StreamObserver<EnregistrerPrelevementResponse> responseObserver) {
                        collectionRequest.set(request);
                        responseObserver.onNext(EnregistrerPrelevementResponse.newBuilder()
                                .setNumeroDonNational("DON-42")
                                .setStatut("QUALIFIE")
                                .build());
                        responseObserver.onCompleted();
                    }

                    @Override
                    public void delivrerCertificat(
                            DelivrerCertificatRequest request,
                            StreamObserver<DelivrerCertificatResponse> responseObserver) {
                        certificateRequest.set(request);
                        responseObserver.onNext(DelivrerCertificatResponse.newBuilder()
                                .setNumeroCertificat("CERT-42")
                                .setDateEmission("2026-12-01")
                                .setStatut("VALIDE")
                                .build());
                        responseObserver.onCompleted();
                    }
                })
                .build()
                .start();

        BloodRulesProperties properties = new BloodRulesProperties();
        properties.setDonStockGrpcTarget("static://localhost:" + server.getPort());
        properties.setGrpcDeadlineMs(1000);
        client = new DonStockGrpcClient(properties);
    }

    @AfterEach
    void tearDown() {
        if (client != null) {
            client.closeChannel();
        }
        if (server != null) {
            server.shutdownNow();
        }
    }

    @Test
    void collectionRequestMapsDonationAndDonorFields() {
        Don donation = donation();

        var response = client.enregistrerPrelevement(
                donation,
                LocalDate.of(2026, 11, 30),
                450);

        assertTrue(response.isPresent());
        assertEquals("DON-42", response.orElseThrow().getNumeroDonNational());
        assertEquals("42", collectionRequest.get().getDonId());
        assertEquals("7", collectionRequest.get().getDonneurId());
        assertEquals("3", collectionRequest.get().getCentreId());
        assertEquals(GroupeSanguin.A_POS, collectionRequest.get().getGroupeSanguin());
        assertEquals(450, collectionRequest.get().getVolumeMl());
        assertEquals("2026-11-30", collectionRequest.get().getDatePrelevement());
    }

    @Test
    void collectionUsesTheConfiguredStockPlace() {
        BloodRulesProperties properties = new BloodRulesProperties();
        properties.setDonStockGrpcTarget("static://localhost:" + server.getPort());
        properties.setGrpcDeadlineMs(1000);
        properties.setCentresStock("3:lieu-chu-hbs");
        DonStockGrpcClient mapped = new DonStockGrpcClient(properties);
        try {
            mapped.enregistrerPrelevement(donation(), LocalDate.of(2026, 11, 30), 450);
            assertEquals("lieu-chu-hbs", collectionRequest.get().getCentreId());
        } finally {
            mapped.closeChannel();
        }
    }

    @Test
    void certificateRequestMapsNationalNumberAndDonationDate() {
        Don donation = donation();
        donation.setNumeroDonNational("DON-42");

        var response = client.delivrerCertificat(donation, LocalDate.of(2026, 11, 30));

        assertTrue(response.isPresent());
        assertEquals("CERT-42", response.orElseThrow().getNumeroCertificat());
        assertEquals("42", certificateRequest.get().getDonId());
        assertEquals("DON-42", certificateRequest.get().getNumeroDonNational());
        assertEquals("7", certificateRequest.get().getDonneurRef());
        assertEquals("3", certificateRequest.get().getCentreId());
        assertEquals("2026-11-30", certificateRequest.get().getDateDon());
    }

    private static Don donation() {
        Donneur donor = new Donneur();
        donor.setId(7L);
        donor.setGroupeSanguin("A_POS");
        Centre centre = new Centre();
        centre.setId(3L);
        Don donation = new Don();
        donation.setId(42L);
        donation.setDonneur(donor);
        donation.setCentre(centre);
        return donation;
    }
}

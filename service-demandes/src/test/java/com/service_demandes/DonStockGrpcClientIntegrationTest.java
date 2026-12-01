package com.service_demandes;

import com.service_demandes.client.DonStockGrpcClient;
import com.service_demandes.client.DonStockIndisponibleException;
import com.service_demandes.client.ReservationCommande;
import com.service_demandes.client.ReservationResultat;
import com.service_demandes.client.StatutReservation;
import com.service_demandes.config.DemandesRulesProperties;
import com.service_demandes.entity.Composant;
import com.service_demandes.entity.GroupeSanguin;
import com.service_demandes.entity.Urgence;
import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.iit.blood.donstock.v1.DonStockServiceGrpc;
import tn.iit.blood.donstock.v1.NiveauStockMessage;
import tn.iit.blood.donstock.v1.SuivreNiveauxStockRequest;
import tn.iit.blood.donstock.v1.VerifierEtReserverRequest;
import tn.iit.blood.donstock.v1.VerifierEtReserverResponse;
import tn.iit.blood.donstock.v1.ConsulterReservationRequest;
import tn.iit.blood.donstock.v1.ConsulterReservationResponse;
import tn.iit.blood.donstock.v1.EnregistrerPrelevementRequest;
import tn.iit.blood.donstock.v1.EnregistrerPrelevementResponse;
import tn.iit.blood.donstock.v1.DelivrerCertificatRequest;
import tn.iit.blood.donstock.v1.DelivrerCertificatResponse;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests d'intégration in-process de {@link DonStockGrpcClient} (S6-12).
 *
 * <p>Un faux serveur gRPC in-process est démarré pour chaque test.
 * Cela valide le comportement wire du client : deadline, mappers proto↔domaine
 * et gestion des codes de statut gRPC.</p>
 */
class DonStockGrpcClientIntegrationTest {

    private static final String SERVER_NAME = "test-don-stock";

    private Server fakeServer;
    private ManagedChannel channel;
    private DonStockGrpcClient client;

    // Comportements configurables du faux serveur
    private final AtomicReference<tn.iit.blood.donstock.v1.StatutReservation> statutVerifier =
            new AtomicReference<>(tn.iit.blood.donstock.v1.StatutReservation.RESERVEE_STOCK_LOCAL);
    private final AtomicReference<Status> erreurVerifier = new AtomicReference<>(null);
    private final AtomicReference<Status> erreurConsulter = new AtomicReference<>(null);

    // -------------------------------------------------------------------------
    // Faux serveur gRPC in-process
    // -------------------------------------------------------------------------

    private final DonStockServiceGrpc.DonStockServiceImplBase fakeService =
            new DonStockServiceGrpc.DonStockServiceImplBase() {

        @Override
        public void verifierEtReserver(VerifierEtReserverRequest request,
                                       StreamObserver<VerifierEtReserverResponse> responseObserver) {
            Status err = erreurVerifier.get();
            if (err != null) {
                responseObserver.onError(err.asRuntimeException());
                return;
            }
            responseObserver.onNext(VerifierEtReserverResponse.newBuilder()
                    .setStatut(statutVerifier.get())
                    .setReference("REF-TEST-001")
                    .build());
            responseObserver.onCompleted();
        }

        @Override
        public void consulterReservation(ConsulterReservationRequest request,
                                         StreamObserver<ConsulterReservationResponse> responseObserver) {
            Status err = erreurConsulter.get();
            if (err != null) {
                responseObserver.onError(err.asRuntimeException());
                return;
            }
            responseObserver.onNext(ConsulterReservationResponse.newBuilder()
                    .setDemandeId(request.getDemandeId())
                    .setStatut(tn.iit.blood.donstock.v1.StatutReservation.LIVREE)
                    .build());
            responseObserver.onCompleted();
        }

        @Override
        public void enregistrerPrelevement(EnregistrerPrelevementRequest request,
                                           StreamObserver<EnregistrerPrelevementResponse> responseObserver) {
            responseObserver.onNext(EnregistrerPrelevementResponse.newBuilder()
                    .setNumeroDonNational("DN-2026-000001")
                    .setStatut("QUALIFICATION_EN_COURS")
                    .build());
            responseObserver.onCompleted();
        }

        @Override
        public void delivrerCertificat(DelivrerCertificatRequest request,
                                       StreamObserver<DelivrerCertificatResponse> responseObserver) {
            responseObserver.onNext(DelivrerCertificatResponse.newBuilder()
                    .setNumeroCertificat("CERT-2026-000001")
                    .setStatut("VALIDE")
                    .build());
            responseObserver.onCompleted();
        }

        @Override
        public void suivreNiveauxStock(SuivreNiveauxStockRequest request,
                                       StreamObserver<NiveauStockMessage> responseObserver) {
            responseObserver.onNext(NiveauStockMessage.newBuilder()
                    .setLieuId("HOP-TEST")
                    .setGroupeSanguin(tn.iit.blood.donstock.v1.GroupeSanguin.O_NEG)
                    .setComposant(tn.iit.blood.donstock.v1.Composant.CGR)
                    .setDisponible(5)
                    .setSeuilAlerte(3)
                    .setNiveau(tn.iit.blood.donstock.v1.Niveau.MOYEN)
                    .build());
            responseObserver.onCompleted();
        }
    };

    // -------------------------------------------------------------------------
    // Cycle de vie
    // -------------------------------------------------------------------------

    @BeforeEach
    void demarrer() throws IOException {
        fakeServer = InProcessServerBuilder
                .forName(SERVER_NAME)
                .directExecutor()
                .addService(fakeService)
                .build()
                .start();

        channel = InProcessChannelBuilder
                .forName(SERVER_NAME)
                .directExecutor()
                .build();

        DemandesRulesProperties props = new DemandesRulesProperties();
        props.setDonStockGrpcTarget(SERVER_NAME); // in-process, valeur ignorée (canal injecté)
        props.setGrpcDeadlineMs(2000);

        client = new DonStockGrpcClient(props);
        // Injecter le canal in-process directement
        client.injecterCanalPourTests(channel);
    }

    @AfterEach
    void arreter() {
        channel.shutdownNow();
        fakeServer.shutdownNow();
    }

    // -------------------------------------------------------------------------
    // Tests VerifierEtReserver
    // -------------------------------------------------------------------------

    @Test
    void verifierEtReserver_retourneReserveLocalement() {
        statutVerifier.set(tn.iit.blood.donstock.v1.StatutReservation.RESERVEE_STOCK_LOCAL);

        ReservationResultat resultat = client.verifierEtReserver(uneCommande());

        assertThat(resultat.statut()).isEqualTo(StatutReservation.RESERVEE_STOCK_LOCAL);
        assertThat(resultat.reference()).isEqualTo("REF-TEST-001");
    }

    @Test
    void verifierEtReserver_retourneApprovisionnementCommande() {
        statutVerifier.set(tn.iit.blood.donstock.v1.StatutReservation.APPROVISIONNEMENT_COMMANDE);

        ReservationResultat resultat = client.verifierEtReserver(uneCommande());

        assertThat(resultat.statut()).isEqualTo(StatutReservation.APPROVISIONNEMENT_COMMANDE);
    }

    @Test
    void verifierEtReserver_retourneStockInsuffisant() {
        statutVerifier.set(tn.iit.blood.donstock.v1.StatutReservation.STOCK_INSUFFISANT_PARTOUT);

        ReservationResultat resultat = client.verifierEtReserver(uneCommande());

        assertThat(resultat.statut()).isEqualTo(StatutReservation.STOCK_INSUFFISANT_PARTOUT);
    }

    @Test
    void verifierEtReserver_leveIndisponibleSurUNAVAILABLE() {
        erreurVerifier.set(Status.UNAVAILABLE);

        assertThatThrownBy(() -> client.verifierEtReserver(uneCommande()))
                .isInstanceOf(DonStockIndisponibleException.class);
    }

    @Test
    void verifierEtReserver_leveIndisponibleSurDEADLINE_EXCEEDED() {
        erreurVerifier.set(Status.DEADLINE_EXCEEDED);

        assertThatThrownBy(() -> client.verifierEtReserver(uneCommande()))
                .isInstanceOf(DonStockIndisponibleException.class);
    }

    @Test
    void verifierEtReserver_leveIndisponibleSurNOT_FOUND() {
        erreurVerifier.set(Status.NOT_FOUND);

        assertThatThrownBy(() -> client.verifierEtReserver(uneCommande()))
                .isInstanceOf(DonStockIndisponibleException.class);
    }

    // -------------------------------------------------------------------------
    // Tests ConsulterReservation
    // -------------------------------------------------------------------------

    @Test
    void consulterReservation_retourneLivree() {
        var resultat = client.consulterReservation(UUID.randomUUID());

        assertThat(resultat).isPresent();
        assertThat(resultat.get().statut()).isEqualTo(StatutReservation.LIVREE);
    }

    @Test
    void consulterReservation_retourneVideSurNOT_FOUND() {
        erreurConsulter.set(Status.NOT_FOUND);

        var resultat = client.consulterReservation(UUID.randomUUID());

        assertThat(resultat).isEmpty();
    }

    // -------------------------------------------------------------------------
    // Test stream SuivreNiveauxStock
    // -------------------------------------------------------------------------

    @Test
    void streamNiveauxStock_recuitUnMessage() throws InterruptedException {
        List<NiveauStockMessage> reçus = new ArrayList<>();
        CountDownLatch termine = new CountDownLatch(1);

        client.ouvrirStreamNiveauxStock(null,
                msg -> reçus.add(msg),
                err -> termine.countDown());

        assertThat(termine.await(3, TimeUnit.SECONDS)).isTrue();
        assertThat(reçus).hasSize(1);
        assertThat(reçus.get(0).getLieuId()).isEqualTo("HOP-TEST");
    }

    // -------------------------------------------------------------------------
    // Helper
    // -------------------------------------------------------------------------

    private ReservationCommande uneCommande() {
        return new ReservationCommande(
                UUID.randomUUID(),
                "HOP-SFX-01",
                GroupeSanguin.O_NEG,
                Composant.CGR,
                3,
                Urgence.HAUTE);
    }
}

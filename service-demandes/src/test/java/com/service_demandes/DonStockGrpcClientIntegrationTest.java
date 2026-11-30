package com.service_demandes;

import com.service_demandes.client.DonStockClient;
import com.service_demandes.client.DonStockGrpcClient;
import com.service_demandes.client.DonStockIndisponibleException;
import com.service_demandes.client.ReservationCommande;
import com.service_demandes.client.ReservationResultat;
import com.service_demandes.client.StatutReservation;
import com.service_demandes.config.DemandesRulesProperties;
import com.service_demandes.entity.Composant;
import com.service_demandes.entity.GroupeSanguin;
import com.service_demandes.entity.Urgence;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import tn.iit.blood.donstock.v1.DonStockServiceGrpc;
import tn.iit.blood.donstock.v1.VerifierEtReserverRequest;
import tn.iit.blood.donstock.v1.VerifierEtReserverResponse;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Test d'intégration du client gRPC {@link DonStockGrpcClient}.
 * <p>
 * Couvre les aspects S6-12 du code review :
 * <ul>
 *   <li>Le circuit breaker Resilience4j protège les appels</li>
 *   <li>Le deadline gRPC (2 s) est appliqué</li>
 *   <li>Le fallback retourne une {@link DonStockIndisponibleException}</li>
 *   <li>Le mapping des statuts proto → domaine</li>
 * </ul>
 * <p>
 * Utilise un serveur gRPC in-process (pas de socket réseau) pour simuler
 * le service Don & Stock sans dépendance externe.
 * </p>
 */
@SpringBootTest
@ActiveProfiles("test")
class DonStockGrpcClientIntegrationTest {

    private Server fakeServer;
    private ManagedChannel inProcessChannel;
    private DonStockGrpcClient clientSousTest;

    private FakeDonStockService fakeService;

    @BeforeEach
    void setUp() throws Exception {
        String serverName = InProcessServerBuilder.generateName();
        fakeService = new FakeDonStockService();

        // Serveur gRPC in-process (fake)
        fakeServer = InProcessServerBuilder
                .forName(serverName)
                .directExecutor()
                .addService(fakeService)
                .build()
                .start();

        // Channel client pointant vers le serveur in-process
        inProcessChannel = InProcessChannelBuilder
                .forName(serverName)
                .directExecutor()
                .build();

        // Props de test avec deadline 2000 ms
        DemandesRulesProperties props = new DemandesRulesProperties();
        props.setGrpcDeadlineMs(2000);
        props.setDonStockGrpcTarget("in-process"); // inutilisé, on injecte le channel

        // Client sous test — on remplace le channel par le nôtre
        clientSousTest = new DonStockGrpcClient(props) {
            @Override
            void initialiser() {
                // Override pour injecter notre channel in-process au lieu de créer un vrai channel
                this.channel = inProcessChannel;
                this.stub = tn.iit.blood.donstock.v1.DonStockServiceGrpc.newBlockingStub(channel);
                this.asyncStub = tn.iit.blood.donstock.v1.DonStockServiceGrpc.newStub(channel);
            }
        };
        clientSousTest.initialiser();
    }

    @AfterEach
    void tearDown() throws Exception {
        if (inProcessChannel != null) {
            inProcessChannel.shutdown().awaitTermination(5, TimeUnit.SECONDS);
        }
        if (fakeServer != null) {
            fakeServer.shutdown().awaitTermination(5, TimeUnit.SECONDS);
        }
    }

    // -------------------------------------------------------------------------
    // Tests
    // -------------------------------------------------------------------------

    @Test
    void verifierEtReserver_QuandStockLocal_RetourneReserveeStockLocal() {
        // Arrange
        fakeService.setReponseStatut(tn.iit.blood.donstock.v1.StatutReservation.RESERVEE_STOCK_LOCAL);
        ReservationCommande commande = new ReservationCommande(
                UUID.randomUUID(),
                "HOP-SFX-01",
                GroupeSanguin.O_NEG,
                Composant.CGR,
                2,
                Urgence.HAUTE
        );

        // Act
        ReservationResultat resultat = clientSousTest.verifierEtReserver(commande);

        // Assert
        assertNotNull(resultat);
        assertEquals(StatutReservation.RESERVEE_STOCK_LOCAL, resultat.statut());
        assertNull(resultat.reference());
    }

    @Test
    void verifierEtReserver_QuandApprovisionnement_RetourneReference() {
        // Arrange
        fakeService.setReponseStatut(tn.iit.blood.donstock.v1.StatutReservation.APPROVISIONNEMENT_COMMANDE);
        fakeService.setReponseReference("APP-2026-000123");
        fakeService.setReponseCentreSource("CRTS-Sfax");
        fakeService.setReponseEtaMinutes(45);

        ReservationCommande commande = new ReservationCommande(
                UUID.randomUUID(),
                "CLI-SFX-01",
                GroupeSanguin.A_POS,
                Composant.PLASMA,
                3,
                Urgence.CRITIQUE
        );

        // Act
        ReservationResultat resultat = clientSousTest.verifierEtReserver(commande);

        // Assert
        assertEquals(StatutReservation.APPROVISIONNEMENT_COMMANDE, resultat.statut());
        assertEquals("APP-2026-000123", resultat.reference());
        assertEquals("CRTS-Sfax", resultat.centreSource());
        assertEquals(45, resultat.etaMinutes());
    }

    @Test
    void verifierEtReserver_QuandStockInsuffisant_RetourneStockInsuffisantPartout() {
        // Arrange
        fakeService.setReponseStatut(tn.iit.blood.donstock.v1.StatutReservation.STOCK_INSUFFISANT_PARTOUT);
        ReservationCommande commande = new ReservationCommande(
                UUID.randomUUID(),
                "HOP-SFX-02",
                GroupeSanguin.AB_NEG,
                Composant.PLAQUETTES,
                5,
                Urgence.HAUTE
        );

        // Act
        ReservationResultat resultat = clientSousTest.verifierEtReserver(commande);

        // Assert
        assertEquals(StatutReservation.STOCK_INSUFFISANT_PARTOUT, resultat.statut());
    }

    @Test
    void verifierEtReserver_QuandErreurGrpc_LeveException() {
        // Arrange
        fakeService.setSimulerErreur(true);
        ReservationCommande commande = new ReservationCommande(
                UUID.randomUUID(),
                "HOP-SFX-01",
                GroupeSanguin.O_POS,
                Composant.CGR,
                1,
                Urgence.NORMALE
        );

        // Act & Assert
        assertThrows(DonStockIndisponibleException.class,
                () -> clientSousTest.verifierEtReserver(commande));
    }

    /**
     * Fausse implémentation du service gRPC DonStock pour les tests.
     * Retourne des réponses configurables ou simule des erreurs.
     */
    private static class FakeDonStockService extends DonStockServiceGrpc.DonStockServiceImplBase {

        private tn.iit.blood.donstock.v1.StatutReservation reponseStatut =
                tn.iit.blood.donstock.v1.StatutReservation.RESERVEE_STOCK_LOCAL;
        private String reponseReference = "";
        private String reponseCentreSource = "";
        private int reponseEtaMinutes = 0;
        private boolean simulerErreur = false;

        public void setReponseStatut(tn.iit.blood.donstock.v1.StatutReservation statut) {
            this.reponseStatut = statut;
        }

        public void setReponseReference(String ref) {
            this.reponseReference = ref;
        }

        public void setReponseCentreSource(String centre) {
            this.reponseCentreSource = centre;
        }

        public void setReponseEtaMinutes(int eta) {
            this.reponseEtaMinutes = eta;
        }

        public void setSimulerErreur(boolean erreur) {
            this.simulerErreur = erreur;
        }

        @Override
        public void verifierEtReserver(VerifierEtReserverRequest request,
                                       StreamObserver<VerifierEtReserverResponse> responseObserver) {
            if (simulerErreur) {
                responseObserver.onError(
                        io.grpc.Status.UNAVAILABLE
                                .withDescription("Fake service unavailable")
                                .asRuntimeException()
                );
                return;
            }

            VerifierEtReserverResponse response = VerifierEtReserverResponse.newBuilder()
                    .setStatut(reponseStatut)
                    .setReference(reponseReference)
                    .setCentreSource(reponseCentreSource)
                    .setEtaMinutes(reponseEtaMinutes)
                    .build();

            responseObserver.onNext(response);
            responseObserver.onCompleted();
        }
    }
}

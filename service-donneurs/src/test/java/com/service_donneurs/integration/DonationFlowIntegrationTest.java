package com.service_donneurs.integration;

import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import io.grpc.Server;
import io.grpc.Status;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import io.grpc.stub.StreamObserver;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.service_donneurs.client.DonStockGrpcClient;
import com.service_donneurs.config.BloodRulesProperties;
import com.service_donneurs.model.CertificatStatut;
import com.service_donneurs.model.Don;
import com.service_donneurs.model.EtapeDonType;
import com.service_donneurs.model.StatutSynchro;
import com.service_donneurs.repository.DonRepository;
import com.service_donneurs.service.DonRetryJob;

import tn.iit.blood.donstock.v1.DelivrerCertificatRequest;
import tn.iit.blood.donstock.v1.DelivrerCertificatResponse;
import tn.iit.blood.donstock.v1.DonStockServiceGrpc;
import tn.iit.blood.donstock.v1.EnregistrerPrelevementRequest;
import tn.iit.blood.donstock.v1.EnregistrerPrelevementResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * S3-11 — Integration tests with a real PostgreSQL (Testcontainers) and an
 * in-process fake gRPC server.
 *
 * Scenarios:
 *  1. Full donation reception → entretien → prelevement → repos → certificate EMIS
 *  2. Wrong step order → 409 with the common JSON envelope (S3-10 contract)
 *  3. gRPC UNAVAILABLE → don stays A_SYNCHRONISER, visit still ends, retry job fixes it
 *  4. DelivrerCertificat fails → A_EMETTRE, retry job issues the certificate later
 *  5. 404 on unknown don → common JSON envelope present
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
class DonationFlowIntegrationTest {

    // -----------------------------------------------------------------------
    // PostgreSQL container — one container shared for all tests in this class
    // -----------------------------------------------------------------------

    @Container
    static PostgreSQLContainer<?> postgres =
            new PostgreSQLContainer<>("postgres:18-alpine")
                    .withDatabaseName("donneurs")
                    .withUsername("donneurs")
                    .withPassword("donneurs");

    @DynamicPropertySource
    static void overrideDataSource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url",      postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.flyway.enabled",                   () -> "true");
        registry.add("spring.jpa.hibernate.ddl-auto",           () -> "validate");
        // Centre → lieu_id mapping for the gRPC client
        registry.add("blood.don-stock-centre-ids.CRTS Sfax",       () -> "lieu-crts-sfax");
        registry.add("blood.don-stock-centre-ids.CNTS Tunis",       () -> "lieu-cnts-tunis");
        registry.add("blood.don-stock-centre-ids.CHU Habib Bourguiba", () -> "lieu-chu-hbs");
        registry.add("blood.don-stock-centre-ids.CHU Hedi Chaker",  () -> "lieu-chu-hk");
        registry.add("blood.don-stock-centre-ids.Collecte Mobile",  () -> "lieu-mobile");
    }

    // -----------------------------------------------------------------------
    // In-process fake gRPC server — started/stopped around every test
    // -----------------------------------------------------------------------

    private final AtomicBoolean prelevementShouldFail = new AtomicBoolean(false);
    private final AtomicBoolean certificatShouldFail  = new AtomicBoolean(false);

    private Server grpcServer;

    @BeforeEach
    void startFakeGrpc() throws Exception {
        grpcServer = InProcessServerBuilder.forName("fake-don-stock")
                .directExecutor()
                .addService(new FakeDonStockService())
                .build()
                .start();
    }

    @AfterEach
    void stopFakeGrpc() throws Exception {
        prelevementShouldFail.set(false);
        certificatShouldFail.set(false);
        if (grpcServer != null) {
            grpcServer.shutdownNow();
            grpcServer.awaitTermination(5, TimeUnit.SECONDS);
        }
    }

    // -----------------------------------------------------------------------
    // Override the gRPC client bean so it uses the in-process channel
    // -----------------------------------------------------------------------

    @TestConfiguration
    static class GrpcClientConfig {
        @Bean
        @Primary
        DonStockGrpcClient donStockGrpcClient(BloodRulesProperties rules) {
            var channel = InProcessChannelBuilder.forName("fake-don-stock")
                    .directExecutor()
                    .build();
            return new DonStockGrpcClient(rules, channel);
        }
    }

    // -----------------------------------------------------------------------
    // Injected beans
    // -----------------------------------------------------------------------

    @Autowired MockMvc       mvc;
    @Autowired ObjectMapper  json;
    @Autowired DonRepository donRepository;
    @Autowired DonRetryJob   retryJob;

    // -----------------------------------------------------------------------
    // Helpers
    // -----------------------------------------------------------------------

    private Long createDonneur() throws Exception {
        String body = json.writeValueAsString(Map.of(
                "cin",           "12345678",
                "nom",           "Ben Ali",
                "prenom",        "Ahmed",
                "dateNaissance", "1990-06-15",
                "poidsKg",       70,
                "groupeSanguin", "A_POS",
                "ville",         "Sfax",
                "premierDon",    false));

        MvcResult res = mvc.perform(post("/api/v1/donneurs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andReturn();

        int status = res.getResponse().getStatus();
        if (status == 409) {
            // CIN already in DB from a previous test — query for it
            MvcResult search = mvc.perform(get("/api/v1/donneurs"))
                    .andReturn();
            List<Map<String, Object>> donors = json.readValue(
                    search.getResponse().getContentAsString(),
                    new TypeReference<>() {});
            return donors.stream()
                    .filter(d -> "12345678".equals(d.get("cin")))
                    .map(d -> Long.valueOf(d.get("id").toString()))
                    .findFirst()
                    .orElse(1L);
        }
        assertThat(status).isEqualTo(201);
        String location = res.getResponse().getHeader("Location");
        return Long.parseLong(location.substring(location.lastIndexOf('/') + 1));
    }

    private Long getCentreId(String nameFragment) throws Exception {
        MvcResult res = mvc.perform(get("/api/v1/centres"))
                .andExpect(status().isOk())
                .andReturn();
        List<Map<String, Object>> centres = json.readValue(
                res.getResponse().getContentAsString(),
                new TypeReference<>() {});
        return centres.stream()
                .filter(c -> c.get("nom").toString().contains(nameFragment))
                .map(c -> Long.valueOf(c.get("id").toString()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Centre not found: " + nameFragment));
    }

    private Long startDon(Long donneurId, Long centreId) throws Exception {
        String body = json.writeValueAsString(Map.of(
                "donneurId",     donneurId,
                "centreId",      centreId,
                "cin",           "12345678",
                "questionnaire", "RAS"));
        MvcResult res = mvc.perform(post("/api/v1/dons")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();
        Map<String, Object> donMap = json.readValue(
                res.getResponse().getContentAsString(), new TypeReference<>() {});
        return Long.valueOf(donMap.get("id").toString());
    }

    private void doEntretien(Long donId) throws Exception {
        String body = json.writeValueAsString(Map.of(
                "tension", "120/80", "hemoglobine", 14.5, "decision", "APTE"));
        mvc.perform(post("/api/v1/dons/" + donId + "/entretien")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());
    }

    private void doPrelevement(Long donId) throws Exception {
        String body = json.writeValueAsString(Map.of("volume", 450, "dureeMinutes", 10));
        mvc.perform(post("/api/v1/dons/" + donId + "/prelevement")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());
    }

    private void doRepos(Long donId) throws Exception {
        String body = json.writeValueAsString(Map.of("dureeMinutes", 15));
        mvc.perform(post("/api/v1/dons/" + donId + "/repos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());
    }

    // -----------------------------------------------------------------------
    // Scenario 1 — Happy path: full visit ends with certificate EMIS
    // -----------------------------------------------------------------------

    @Test
    void fullDonationFlowEndsWithIssuedCertificate() throws Exception {
        Long donneurId = createDonneur();
        Long centreId  = getCentreId("CRTS");

        Long donId = startDon(donneurId, centreId);
        doEntretien(donId);
        doPrelevement(donId);

        Don afterPrelevement = donRepository.findById(donId).orElseThrow();
        assertThat(afterPrelevement.getStatutSynchro()).isEqualTo(StatutSynchro.SYNCHRONISE);
        assertThat(afterPrelevement.getNumeroDonNational()).isEqualTo("ND-" + donId);

        doRepos(donId);

        Don finished = donRepository.findById(donId).orElseThrow();
        assertThat(finished.getEtape()).isEqualTo(EtapeDonType.TERMINE);
        assertThat(finished.getCertificatStatut()).isEqualTo(CertificatStatut.EMIS);
        assertThat(finished.getNumeroCertificat()).isEqualTo("CERT-" + donId);
    }

    // -----------------------------------------------------------------------
    // Scenario 2 — Wrong step order → 409 with the common JSON envelope
    // -----------------------------------------------------------------------

    @Test
    void skippingEntretienGives409WithJsonEnvelope() throws Exception {
        Long donneurId = createDonneur();
        Long centreId  = getCentreId("CRTS");
        Long donId     = startDon(donneurId, centreId);

        // Jump straight to prelevement without entretien → 409
        String body = json.writeValueAsString(Map.of("volume", 450, "dureeMinutes", 10));
        MvcResult res = mvc.perform(post("/api/v1/dons/" + donId + "/prelevement")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict())
                .andReturn();

        Map<String, Object> errorBody = json.readValue(
                res.getResponse().getContentAsString(), new TypeReference<>() {});
        assertThat(errorBody).containsKey("timestamp");
        assertThat(errorBody).containsKey("status");
        assertThat(errorBody).containsKey("error");
        assertThat(errorBody).containsKey("message");
        assertThat(errorBody).containsKey("path");
        assertThat(errorBody.get("status")).isEqualTo(409);
    }

    // -----------------------------------------------------------------------
    // Scenario 3 — gRPC UNAVAILABLE: don stays A_SYNCHRONISER, retry fixes it
    // -----------------------------------------------------------------------

    @Test
    void whenGrpcUnavailableVisitContinuesAndRetryJobFixes() throws Exception {
        prelevementShouldFail.set(true);

        Long donneurId = createDonneur();
        Long centreId  = getCentreId("CRTS");
        Long donId     = startDon(donneurId, centreId);
        doEntretien(donId);
        doPrelevement(donId);   // gRPC will fail silently

        Don pending = donRepository.findById(donId).orElseThrow();
        assertThat(pending.getStatutSynchro()).isEqualTo(StatutSynchro.A_SYNCHRONISER);
        assertThat(pending.getEtape()).isEqualTo(EtapeDonType.PRELEVEMENT);

        // Restore the server and run the retry job
        prelevementShouldFail.set(false);
        retryJob.retryPendingDonations();

        Don retried = donRepository.findById(donId).orElseThrow();
        assertThat(retried.getStatutSynchro()).isEqualTo(StatutSynchro.SYNCHRONISE);
        assertThat(retried.getNumeroDonNational()).isEqualTo("ND-" + donId);
    }

    // -----------------------------------------------------------------------
    // Scenario 4 — DelivrerCertificat fails → A_EMETTRE, retry issues it
    // -----------------------------------------------------------------------

    @Test
    void whenCertificateFailsRetryJobIssuesItLater() throws Exception {
        certificatShouldFail.set(true);

        Long donneurId = createDonneur();
        Long centreId  = getCentreId("CRTS");
        Long donId     = startDon(donneurId, centreId);
        doEntretien(donId);
        doPrelevement(donId);
        doRepos(donId);         // TERMINE, but certificate call will fail

        Don done = donRepository.findById(donId).orElseThrow();
        assertThat(done.getEtape()).isEqualTo(EtapeDonType.TERMINE);
        assertThat(done.getCertificatStatut()).isEqualTo(CertificatStatut.A_EMETTRE);

        certificatShouldFail.set(false);
        retryJob.retryPendingDonations();

        Don certified = donRepository.findById(donId).orElseThrow();
        assertThat(certified.getCertificatStatut()).isEqualTo(CertificatStatut.EMIS);
        assertThat(certified.getNumeroCertificat()).isEqualTo("CERT-" + donId);
    }

    // -----------------------------------------------------------------------
    // Scenario 5 — Unknown don → 404 with common JSON envelope (S3-10 check)
    // -----------------------------------------------------------------------

    @Test
    void unknownDonReturns404WithJsonEnvelope() throws Exception {
        MvcResult res = mvc.perform(get("/api/v1/dons/99999"))
                .andExpect(status().isNotFound())
                .andReturn();

        Map<String, Object> body = json.readValue(
                res.getResponse().getContentAsString(), new TypeReference<>() {});
        assertThat(body).containsKey("timestamp");
        assertThat(body).containsKey("status");
        assertThat(body).containsKey("error");
        assertThat(body).containsKey("message");
        assertThat(body).containsKey("path");
        assertThat(body.get("status")).isEqualTo(404);
        assertThat(body.get("path").toString()).contains("/api/v1/dons/99999");
    }

    // -----------------------------------------------------------------------
    // Fake gRPC service — behaviour driven by AtomicBoolean flags
    // -----------------------------------------------------------------------

    private class FakeDonStockService extends DonStockServiceGrpc.DonStockServiceImplBase {

        @Override
        public void enregistrerPrelevement(
                EnregistrerPrelevementRequest request,
                StreamObserver<EnregistrerPrelevementResponse> observer) {

            if (prelevementShouldFail.get()) {
                observer.onError(Status.UNAVAILABLE
                        .withDescription("fake server down")
                        .asRuntimeException());
                return;
            }
            observer.onNext(EnregistrerPrelevementResponse.newBuilder()
                    .setNumeroDonNational("ND-" + request.getDonId())
                    .setStatut("QUALIFICATION_EN_COURS")
                    .build());
            observer.onCompleted();
        }

        @Override
        public void delivrerCertificat(
                DelivrerCertificatRequest request,
                StreamObserver<DelivrerCertificatResponse> observer) {

            if (certificatShouldFail.get()) {
                observer.onError(Status.UNAVAILABLE
                        .withDescription("CNTS down")
                        .asRuntimeException());
                return;
            }
            observer.onNext(DelivrerCertificatResponse.newBuilder()
                    .setNumeroCertificat("CERT-" + request.getDonId())
                    .setDateEmission("2026-11-30")
                    .setStatut("VALIDE")
                    .build());
            observer.onCompleted();
        }
    }
}

package com.service_donneurs.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;

import com.service_donneurs.client.DonStockGrpcClient;
import com.service_donneurs.config.BloodRulesProperties;
import com.service_donneurs.dto.PrelevementRequest;
import com.service_donneurs.dto.ReposRequest;
import com.service_donneurs.model.CertificatStatut;
import com.service_donneurs.model.Centre;
import com.service_donneurs.model.Don;
import com.service_donneurs.model.Donneur;
import com.service_donneurs.model.EtapeDon;
import com.service_donneurs.model.EtapeDonType;
import com.service_donneurs.model.StatutSynchro;
import com.service_donneurs.repository.AjournementRepository;
import com.service_donneurs.repository.CentreRepository;
import com.service_donneurs.repository.DonRepository;
import com.service_donneurs.repository.DonneurRepository;
import com.service_donneurs.repository.EtapeDonRepository;
import com.service_donneurs.repository.RendezVousRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import tn.iit.blood.donstock.v1.DelivrerCertificatResponse;
import tn.iit.blood.donstock.v1.EnregistrerPrelevementResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DonServiceGrpcIntegrationTest {

    @Mock
    private DonRepository donRepository;

    @Mock
    private EtapeDonRepository etapeDonRepository;

    @Mock
    private DonneurRepository donneurRepository;

    @Mock
    private CentreRepository centreRepository;

    @Mock
    private RendezVousRepository rendezVousRepository;

    @Mock
    private EligibilityService eligibilityService;

    @Mock
    private AjournementRepository ajournementRepository;

    @Mock
    private DonStockGrpcClient donStockGrpcClient;

    private DonService service;
    private BloodRulesProperties rules;
    private Don don;
    private EtapeDon prelevement;

    @BeforeEach
    void setUp() {
        rules = new BloodRulesProperties();
        service = new DonService(
                donRepository,
                etapeDonRepository,
                donneurRepository,
                centreRepository,
                rendezVousRepository,
                eligibilityService,
                ajournementRepository,
                rules,
                donStockGrpcClient);
        don = createDon(EtapeDonType.ENTRETIEN_MEDICAL);
        prelevement = new EtapeDon();
        prelevement.setDon(don);
        prelevement.setEtape(EtapeDonType.PRELEVEMENT);
        prelevement.setDateHeure(LocalDateTime.of(2026, 3, 5, 10, 30));
        prelevement.setDonnees("Volume=450,Duree=10");
        when(donRepository.save(any(Don.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void prelevementIsDeclaredAndNationalNumberStored() {
        when(donRepository.findById(5L)).thenReturn(Optional.of(don));
        when(donStockGrpcClient.enregistrerPrelevement(
                eq(don), any(LocalDate.class), eq(450)))
                .thenReturn(Optional.of(EnregistrerPrelevementResponse.newBuilder()
                        .setNumeroDonNational("ND-5")
                        .setStatut("QUALIFIE")
                        .build()));

        Don result = service.prelevement(5L, new PrelevementRequest(450, 10));

        assertThat(result.getEtape()).isEqualTo(EtapeDonType.PRELEVEMENT);
        assertThat(result.getStatutSynchro()).isEqualTo(StatutSynchro.SYNCHRONISE);
        assertThat(result.getNumeroDonNational()).isEqualTo("ND-5");
        verify(donStockGrpcClient).enregistrerPrelevement(
                eq(don), any(LocalDate.class), eq(450));
    }

    @Test
    void certificateIsIssuedOnlyAfterTheVisitFinishes() {
        don.setEtape(EtapeDonType.PRELEVEMENT);
        don.setStatutSynchro(StatutSynchro.SYNCHRONISE);
        don.setNumeroDonNational("ND-5");
        don.setCertificatStatut(CertificatStatut.A_EMETTRE);
        when(donRepository.findById(5L)).thenReturn(Optional.of(don));
        when(etapeDonRepository.findFirstByDon_IdAndEtapeOrderByDateHeureDesc(
                5L, EtapeDonType.PRELEVEMENT)).thenReturn(Optional.of(prelevement));
        when(donStockGrpcClient.delivrerCertificat(don, prelevement.getDateHeure().toLocalDate()))
                .thenReturn(Optional.of(DelivrerCertificatResponse.newBuilder()
                        .setNumeroCertificat("CERT-5")
                        .setDateEmission("2026-03-05")
                        .setStatut("VALIDE")
                        .build()));

        Don result = service.repos(5L, new ReposRequest(15));

        assertThat(result.getEtape()).isEqualTo(EtapeDonType.TERMINE);
        assertThat(result.getCertificatStatut()).isEqualTo(CertificatStatut.EMIS);
        assertThat(result.getNumeroCertificat()).isEqualTo("CERT-5");
        verify(donStockGrpcClient).delivrerCertificat(
                don, prelevement.getDateHeure().toLocalDate());
    }

    @Test
    void unsynchronizedDonationDoesNotRequestCertificatePrematurely() {
        don.setEtape(EtapeDonType.PRELEVEMENT);
        don.setStatutSynchro(StatutSynchro.A_SYNCHRONISER);
        don.setCertificatStatut(CertificatStatut.A_EMETTRE);
        when(donRepository.findById(5L)).thenReturn(Optional.of(don));

        Don result = service.repos(5L, new ReposRequest(15));

        assertThat(result.getEtape()).isEqualTo(EtapeDonType.TERMINE);
        assertThat(result.getCertificatStatut()).isEqualTo(CertificatStatut.A_EMETTRE);
        verify(donStockGrpcClient, org.mockito.Mockito.never())
                .delivrerCertificat(any(Don.class), any(LocalDate.class));
    }

    private static Don createDon(EtapeDonType etape) {
        Don don = new Don();
        don.setId(5L);
        don.setEtape(etape);
        don.setStatutSynchro(StatutSynchro.A_SYNCHRONISER);
        don.setCertificatStatut(CertificatStatut.A_EMETTRE);

        Donneur donneur = new Donneur();
        donneur.setId(42L);
        donneur.setGroupeSanguin("A_POS");
        don.setDonneur(donneur);

        Centre centre = new Centre();
        centre.setId(3L);
        centre.setNom("CNTS Tunis");
        don.setCentre(centre);
        return don;
    }
}

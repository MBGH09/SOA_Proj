package com.service_donneurs.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;

import com.service_donneurs.dto.CertificatResponse;
import com.service_donneurs.dto.CertificatVerificationResponse;
import com.service_donneurs.model.CertificatStatut;
import com.service_donneurs.model.Centre;
import com.service_donneurs.model.Don;
import com.service_donneurs.model.Donneur;
import com.service_donneurs.model.EtapeDon;
import com.service_donneurs.model.EtapeDonType;
import com.service_donneurs.model.StatutSynchro;
import com.service_donneurs.repository.DonRepository;
import com.service_donneurs.repository.EtapeDonRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CertificatServiceTest {

    @Mock
    private DonRepository donRepository;

    @Mock
    private EtapeDonRepository etapeDonRepository;

    private CertificatService service;
    private Don don;
    private EtapeDon prelevement;

    @BeforeEach
    void setUp() {
        service = new CertificatService(donRepository, etapeDonRepository);
        don = new Don();
        don.setId(5L);
        don.setEtape(EtapeDonType.TERMINE);
        don.setStatutSynchro(StatutSynchro.SYNCHRONISE);
        don.setCertificatStatut(CertificatStatut.EMIS);
        don.setNumeroDonNational("ND-5");
        don.setNumeroCertificat("CERT-5");
        don.setDateCertificat(LocalDate.of(2026, 3, 5));

        Donneur donneur = new Donneur();
        donneur.setId(42L);
        donneur.setNom("Ben Salem");
        donneur.setPrenom("Amira");
        donneur.setCin("12345678");
        don.setDonneur(donneur);

        Centre centre = new Centre();
        centre.setId(3L);
        centre.setNom("CNTS Tunis");
        don.setCentre(centre);

        prelevement = new EtapeDon();
        prelevement.setEtape(EtapeDonType.PRELEVEMENT);
        prelevement.setDateHeure(LocalDateTime.of(2026, 3, 5, 10, 30));
        prelevement.setDonnees("Volume=450,Duree=10");
    }

    @Test
    void donorCanReadTheirCertificateUsingTheMappedBusinessId() {
        when(donRepository.findById(5L)).thenReturn(Optional.of(don));
        when(etapeDonRepository.findFirstByDon_IdAndEtapeOrderByDateHeureDesc(
                5L, EtapeDonType.PRELEVEMENT)).thenReturn(Optional.of(prelevement));

        CertificatResponse response = service.getCertificat(5L, "42", "DONOR");

        assertThat(response.numeroCertificat()).isEqualTo("CERT-5");
        assertThat(response.cinMasque()).isEqualTo("******78");
        assertThat(response.volumeMl()).isEqualTo(450);
    }

    @Test
    void donorCannotReadAnotherDonorsCertificate() {
        when(donRepository.findById(5L)).thenReturn(Optional.of(don));

        assertThatThrownBy(() -> service.getCertificat(5L, "99", "DONOR"))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("403");
    }

    @Test
    void certificateIsUnavailableBeforeDonationFinishes() {
        don.setEtape(EtapeDonType.PRELEVEMENT);
        when(donRepository.findById(5L)).thenReturn(Optional.of(don));

        assertThatThrownBy(() -> service.getCertificat(5L, "42", "DONOR"))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("409");
    }

    @Test
    void publicVerificationReturnsOnlyValidityDateAndCentre() {
        when(donRepository.findByNumeroCertificatAndCertificatStatut(
                "CERT-5", CertificatStatut.EMIS)).thenReturn(Optional.of(don));

        CertificatVerificationResponse response = service.verifierCertificat("CERT-5");

        assertThat(response.valide()).isTrue();
        assertThat(response.date()).isEqualTo(LocalDate.of(2026, 3, 5));
        assertThat(response.centre()).isEqualTo("CNTS Tunis");
    }

    @Test
    void pdfContainsValidPdfHeader() {
        when(donRepository.findById(5L)).thenReturn(Optional.of(don));
        when(etapeDonRepository.findFirstByDon_IdAndEtapeOrderByDateHeureDesc(
                5L, EtapeDonType.PRELEVEMENT)).thenReturn(Optional.of(prelevement));

        byte[] pdf = service.getCertificatPdf(5L, "42", "DONOR");

        assertThat(new String(pdf, 0, 4)).isEqualTo("%PDF");
    }
}

package com.service_donneurs.service;

import java.time.LocalDate;
import java.util.Optional;

import com.service_donneurs.model.Centre;
import com.service_donneurs.model.CertificatStatut;
import com.service_donneurs.model.Don;
import com.service_donneurs.model.Donneur;
import com.service_donneurs.model.EtapeDonType;
import com.service_donneurs.config.BloodRulesProperties;
import com.service_donneurs.config.DonorIdentityProperties;
import com.service_donneurs.repository.DonRepository;
import com.service_donneurs.repository.EtapeDonRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CertificatServiceTest {

    @Test
    void ownerCanReadAnIssuedCertificateWithoutHealthData() {
        DonRepository donRepository = mock(DonRepository.class);
        when(donRepository.findById(8L)).thenReturn(Optional.of(completedDon()));
        CertificatService service = service(donRepository);

        var response = service.getByDonId(8L, "3", "DONOR");

        assertEquals("EMIS", response.statut());
        assertEquals("CERT-8", response.numeroCertificat());
        assertEquals("DON-8", response.numeroDonNational());
        assertEquals("Amira Ben Salem", response.nomDonneur());
        assertEquals("****5678", response.cinMasque());
        assertEquals("Centre Sfax", response.centre());
        assertEquals(450, response.volumeMl());
        assertEquals("CNTS", response.autoriteEmettrice());
        assertTrue(new String(service.createPdf(response), java.nio.charset.StandardCharsets.US_ASCII)
                .startsWith("%PDF"));
    }

    @Test
    void configuredDemoDonorSubjectCanReadItsMappedCertificate() {
        DonRepository donRepository = mock(DonRepository.class);
        when(donRepository.findById(8L)).thenReturn(Optional.of(completedDon()));
        CertificatService service = service(donRepository);

        var response = service.getByDonId(8L, "donor", "DONOR");

        assertEquals("EMIS", response.statut());
    }

    @Test
    void completedDonationCanReturnCertificatePreparationStatus() {
        DonRepository donRepository = mock(DonRepository.class);
        Don don = completedDon();
        don.setCertificatStatut(CertificatStatut.A_EMETTRE);
        don.setNumeroCertificat(null);
        when(donRepository.findById(8L)).thenReturn(Optional.of(don));
        CertificatService service = service(donRepository);

        var response = service.getByDonId(8L, "3", "DONOR");

        assertEquals("EN_PREPARATION", response.statut());
        assertNull(response.numeroCertificat());
    }

    @Test
    void anotherDonorCannotReadTheCertificate() {
        DonRepository donRepository = mock(DonRepository.class);
        when(donRepository.findById(8L)).thenReturn(Optional.of(completedDon()));
        CertificatService service = service(donRepository);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.getByDonId(8L, "9", "DONOR"));

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
    }

    @Test
    void staffCanReadCertificateWithNonNumericLoginIdentity() {
        DonRepository donRepository = mock(DonRepository.class);
        when(donRepository.findById(8L)).thenReturn(Optional.of(completedDon()));
        CertificatService service = service(donRepository);

        var response = service.getByDonId(8L, "staff", "STAFF_CENTRE");

        assertEquals("EMIS", response.statut());
    }

    @Test
    void unfinishedDonationCannotReturnItsCertificate() {
        DonRepository donRepository = mock(DonRepository.class);
        Don don = completedDon();
        don.setEtape(EtapeDonType.PRELEVEMENT);
        when(donRepository.findById(8L)).thenReturn(Optional.of(don));
        CertificatService service = service(donRepository);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.getByDonId(8L, "3", "DONOR"));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
    }

    @Test
    void publicVerificationByNumberReturnsOnlyValidityDateAndCentre() {
        DonRepository donRepository = mock(DonRepository.class);
        when(donRepository.findByNumeroCertificat("CERT-8"))
                .thenReturn(Optional.of(completedDon()));
        CertificatService service = service(donRepository);

        var response = service.verifierParNumero("CERT-8");

        assertTrue(response.valid());
        assertEquals(LocalDate.of(2026, 12, 1), response.date());
        assertEquals("Centre Sfax", response.centre());
    }

    @Test
    void publicVerificationDoesNotExposeCertificatesThatAreNotYetIssued() {
        DonRepository donRepository = mock(DonRepository.class);
        Don don = completedDon();
        don.setCertificatStatut(CertificatStatut.A_EMETTRE);
        don.setNumeroCertificat(null);
        when(donRepository.findByNumeroCertificat("CERT-8")).thenReturn(Optional.of(don));
        CertificatService service = service(donRepository);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.verifierParNumero("CERT-8"));

        assertEquals(HttpStatus.NOT_FOUND, exception.getStatusCode());
    }

    private static Don completedDon() {
        Donneur donneur = new Donneur();
        donneur.setId(3L);
        donneur.setNom("Ben Salem");
        donneur.setPrenom("Amira");
        donneur.setCin("12345678");
        Centre centre = new Centre();
        centre.setNom("Centre Sfax");
        Don don = new Don();
        don.setEtape(EtapeDonType.TERMINE);
        don.setCertificatStatut(CertificatStatut.EMIS);
        don.setNumeroCertificat("CERT-8");
        don.setNumeroDonNational("DON-8");
        don.setDateCertificat(LocalDate.of(2026, 12, 1));
        don.setDonneur(donneur);
        don.setCentre(centre);
        return don;
    }

    private static CertificatService service(DonRepository donRepository) {
        DonorIdentityProperties donorIdentity = new DonorIdentityProperties();
        donorIdentity.setDemoDonorSubject("donor");
        donorIdentity.setDemoDonorId(3L);
        return new CertificatService(
                donRepository,
                mock(EtapeDonRepository.class),
                new BloodRulesProperties(),
                donorIdentity);
    }
}

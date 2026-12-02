package com.service_donneurs.service;

import com.service_donneurs.dto.RendezVousRequest;
import com.service_donneurs.config.DonorIdentityProperties;
import com.service_donneurs.model.Donneur;
import com.service_donneurs.model.RendezVous;
import com.service_donneurs.repository.AjournementRepository;
import com.service_donneurs.repository.CentreRepository;
import com.service_donneurs.repository.CreneauRepository;
import com.service_donneurs.repository.DonneurRepository;
import com.service_donneurs.repository.RendezVousRepository;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class RendezVousServiceTest {

    @Test
    void createReturnsNotFoundWhenDonorDoesNotExist() {

        RendezVousRepository rendezVousRepository =
                mock(RendezVousRepository.class);

        DonneurRepository donneurRepository =
                mock(DonneurRepository.class);

        CentreRepository centreRepository =
                mock(CentreRepository.class);

        CreneauRepository creneauRepository =
                mock(CreneauRepository.class);

        EligibilityService eligibilityService =
                mock(EligibilityService.class);

        AjournementRepository ajournementRepository =
                mock(AjournementRepository.class);

        when(donneurRepository.findById(9L))
                .thenReturn(Optional.empty());

        RendezVousService service =
                new RendezVousService(
                        rendezVousRepository,
                        donneurRepository,
                        centreRepository,
                        creneauRepository,
                        eligibilityService,
                        ajournementRepository,
                        donorIdentity());

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.create(
                                new RendezVousRequest(
                                        9L,
                                        1L,
                                        5L,
                                        "EN_LIGNE"),
                                "staff",
                                "STAFF_CENTRE"));

        assertEquals(
                HttpStatus.NOT_FOUND,
                exception.getStatusCode());

        assertEquals(
                "Donneur introuvable",
                exception.getReason());

        verifyNoInteractions(
                centreRepository,
                creneauRepository,
                rendezVousRepository);
    }

    @Test
    void donorCannotCreateAppointmentForAnotherDonor() {
        RendezVousRepository rendezVousRepository = mock(RendezVousRepository.class);
        DonneurRepository donneurRepository = mock(DonneurRepository.class);
        CentreRepository centreRepository = mock(CentreRepository.class);
        CreneauRepository creneauRepository = mock(CreneauRepository.class);
        EligibilityService eligibilityService = mock(EligibilityService.class);
        AjournementRepository ajournementRepository = mock(AjournementRepository.class);
        RendezVousService service = new RendezVousService(
                rendezVousRepository,
                donneurRepository,
                centreRepository,
                creneauRepository,
                eligibilityService,
                ajournementRepository,
                donorIdentity());

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.create(
                        new RendezVousRequest(9L, 1L, 5L, "EN_LIGNE"),
                        "donor",
                        "DONOR"));

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
        verifyNoInteractions(
                rendezVousRepository,
                donneurRepository,
                centreRepository,
                creneauRepository,
                eligibilityService,
                ajournementRepository);
    }

    @Test
    void configuredDonorCanCreateOnlyForItsMappedRecord() {
        DonneurRepository donneurRepository = mock(DonneurRepository.class);
        when(donneurRepository.findById(3L)).thenReturn(Optional.empty());
        RendezVousService service = new RendezVousService(
                mock(RendezVousRepository.class),
                donneurRepository,
                mock(CentreRepository.class),
                mock(CreneauRepository.class),
                mock(EligibilityService.class),
                mock(AjournementRepository.class),
                donorIdentity());

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.create(
                        new RendezVousRequest(3L, 1L, 5L, "EN_LIGNE"),
                        "donor",
                        "DONOR"));

        assertEquals(HttpStatus.NOT_FOUND, exception.getStatusCode());
        assertEquals("Donneur introuvable", exception.getReason());
    }

    @Test
    void donorCannotCancelAnotherDonorsAppointment() {
        RendezVousRepository rendezVousRepository = mock(RendezVousRepository.class);
        RendezVous appointment = appointmentForDonor(9L);
        when(rendezVousRepository.findById(5L)).thenReturn(Optional.of(appointment));
        RendezVousService service = new RendezVousService(
                rendezVousRepository,
                mock(DonneurRepository.class),
                mock(CentreRepository.class),
                mock(CreneauRepository.class),
                mock(EligibilityService.class),
                mock(AjournementRepository.class),
                donorIdentity());

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.annuler(5L, "donor", "DONOR"));

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
        verify(rendezVousRepository, never()).save(any(RendezVous.class));
    }

    @Test
    void donorCannotDeleteAnotherDonorsAppointment() {
        RendezVousRepository rendezVousRepository = mock(RendezVousRepository.class);
        RendezVous appointment = appointmentForDonor(9L);
        when(rendezVousRepository.findById(5L)).thenReturn(Optional.of(appointment));
        RendezVousService service = new RendezVousService(
                rendezVousRepository,
                mock(DonneurRepository.class),
                mock(CentreRepository.class),
                mock(CreneauRepository.class),
                mock(EligibilityService.class),
                mock(AjournementRepository.class),
                donorIdentity());

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.delete(5L, "donor", "DONOR"));

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
        verify(rendezVousRepository, never()).delete(any(RendezVous.class));
    }

    @Test
    void staffCanCancelAnotherDonorsAppointment() {
        RendezVousRepository rendezVousRepository = mock(RendezVousRepository.class);
        RendezVous appointment = appointmentForDonor(9L);
        when(rendezVousRepository.findById(5L)).thenReturn(Optional.of(appointment));
        when(rendezVousRepository.save(appointment)).thenReturn(appointment);
        RendezVousService service = new RendezVousService(
                rendezVousRepository,
                mock(DonneurRepository.class),
                mock(CentreRepository.class),
                mock(CreneauRepository.class),
                mock(EligibilityService.class),
                mock(AjournementRepository.class),
                donorIdentity());

        service.annuler(5L, "staff", "STAFF_CENTRE");

        assertEquals("ANNULE", appointment.getStatut());
        verify(rendezVousRepository).save(appointment);
    }

    private static RendezVous appointmentForDonor(Long donorId) {
        Donneur donor = new Donneur();
        donor.setId(donorId);
        RendezVous appointment = new RendezVous();
        appointment.setDonneur(donor);
        appointment.setStatut("PLANIFIE");
        return appointment;
    }

    private static DonorIdentityProperties donorIdentity() {
        DonorIdentityProperties identity = new DonorIdentityProperties();
        identity.setDemoDonorSubject("donor");
        identity.setDemoDonorId(3L);
        return identity;
    }
}
package com.service_donneurs.service;

import com.service_donneurs.dto.EligibilityResponse;
import com.service_donneurs.dto.RendezVousMoveRequest;
import com.service_donneurs.dto.RendezVousRequest;
import com.service_donneurs.config.DonorIdentityProperties;
import com.service_donneurs.model.Centre;
import com.service_donneurs.model.Creneau;
import com.service_donneurs.model.Donneur;
import com.service_donneurs.model.RendezVous;
import com.service_donneurs.dto.RendezVousResponse;
import com.service_donneurs.repository.AjournementRepository;
import com.service_donneurs.repository.CentreRepository;
import com.service_donneurs.repository.CreneauRepository;
import com.service_donneurs.repository.DonneurRepository;
import com.service_donneurs.repository.RendezVousRepository;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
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
    void createRejectsChannelOutsideTheContract() {
        RendezVousRepository rendezVousRepository = mock(RendezVousRepository.class);
        DonneurRepository donneurRepository = mock(DonneurRepository.class);
        CentreRepository centreRepository = mock(CentreRepository.class);
        CreneauRepository creneauRepository = mock(CreneauRepository.class);
        EligibilityService eligibilityService = mock(EligibilityService.class);
        AjournementRepository ajournementRepository = mock(AjournementRepository.class);
        Donneur donor = new Donneur();
        donor.setId(3L);
        Centre centre = centre(1L);
        Creneau slot = slot(6L, centre, 11, 2);
        when(donneurRepository.findById(3L)).thenReturn(Optional.of(donor));
        when(centreRepository.findById(1L)).thenReturn(Optional.of(centre));
        when(creneauRepository.findByIdForUpdate(6L)).thenReturn(Optional.of(slot));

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
                        new RendezVousRequest(3L, 1L, 6L, "INCONNU"),
                        "staff",
                        "STAFF_CENTRE"));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        verifyNoInteractions(eligibilityService, ajournementRepository, rendezVousRepository);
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

    @Test
    void donorCanMoveOwnAppointmentToAnotherAvailableSlotOnTheSameDay() {
        RendezVousRepository rendezVousRepository = mock(RendezVousRepository.class);
        DonneurRepository donneurRepository = mock(DonneurRepository.class);
        CentreRepository centreRepository = mock(CentreRepository.class);
        CreneauRepository creneauRepository = mock(CreneauRepository.class);
        EligibilityService eligibilityService = mock(EligibilityService.class);
        AjournementRepository ajournementRepository = mock(AjournementRepository.class);
        Donneur donor = new Donneur();
        donor.setId(3L);
        Centre oldCentre = centre(1L);
        Centre newCentre = centre(2L);
        Creneau oldSlot = slot(4L, oldCentre, 9, 2);
        Creneau newSlot = slot(6L, newCentre, 11, 2);
        RendezVous appointment = appointmentForDonor(3L);
        ReflectionTestUtils.setField(appointment, "id", 5L);
        appointment.setCentre(oldCentre);
        appointment.setCreneau(oldSlot);
        appointment.setCanal("EN_LIGNE");

        when(rendezVousRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(appointment));
        when(creneauRepository.findByIdForUpdate(6L)).thenReturn(Optional.of(newSlot));
        when(eligibilityService.verifier(donor, false))
                .thenReturn(new EligibilityResponse(true, ""));
        when(ajournementRepository.findByDonneurId(3L)).thenReturn(List.of());
        when(rendezVousRepository.countByCreneauIdAndStatut(6L, "PLANIFIE")).thenReturn(0L);
        when(rendezVousRepository.findByDonneurIdAndStatut(3L, "PLANIFIE"))
                .thenReturn(List.of(appointment));
        when(rendezVousRepository.save(appointment)).thenReturn(appointment);
        appointment.setDonneur(donor);

        RendezVousResponse response = new RendezVousService(
                rendezVousRepository,
                donneurRepository,
                centreRepository,
                creneauRepository,
                eligibilityService,
                ajournementRepository,
                donorIdentity())
                .deplacer(5L, new RendezVousMoveRequest(6L), "donor", "DONOR");

        assertEquals(6L, response.creneauId());
        assertEquals(2L, response.centreId());
        assertEquals("EN_LIGNE", response.canal());
        assertEquals("PLANIFIE", response.statut());
        verify(rendezVousRepository).save(appointment);
    }

    @Test
    void movingAppointmentToFullSlotReturnsConflictWithoutChangingIt() {
        RendezVousRepository rendezVousRepository = mock(RendezVousRepository.class);
        DonneurRepository donneurRepository = mock(DonneurRepository.class);
        CentreRepository centreRepository = mock(CentreRepository.class);
        CreneauRepository creneauRepository = mock(CreneauRepository.class);
        EligibilityService eligibilityService = mock(EligibilityService.class);
        AjournementRepository ajournementRepository = mock(AjournementRepository.class);
        Donneur donor = new Donneur();
        donor.setId(3L);
        Creneau oldSlot = slot(4L, centre(1L), 9, 2);
        RendezVous appointment = appointmentForDonor(3L);
        ReflectionTestUtils.setField(appointment, "id", 5L);
        appointment.setCreneau(oldSlot);
        Creneau fullSlot = slot(6L, centre(2L), 11, 1);

        when(rendezVousRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(appointment));
        when(creneauRepository.findByIdForUpdate(6L)).thenReturn(Optional.of(fullSlot));
        when(eligibilityService.verifier(donor, false))
                .thenReturn(new EligibilityResponse(true, ""));
        when(ajournementRepository.findByDonneurId(3L)).thenReturn(List.of());
        when(rendezVousRepository.countByCreneauIdAndStatut(6L, "PLANIFIE")).thenReturn(1L);
        appointment.setDonneur(donor);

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
                () -> service.deplacer(
                        5L,
                        new RendezVousMoveRequest(6L),
                        "staff",
                        "STAFF_CENTRE"));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
        assertEquals(oldSlot, appointment.getCreneau());
        verify(rendezVousRepository, never()).save(any(RendezVous.class));
    }

    private static RendezVous appointmentForDonor(Long donorId) {
        Donneur donor = new Donneur();
        donor.setId(donorId);
        RendezVous appointment = new RendezVous();
        appointment.setDonneur(donor);
        appointment.setStatut("PLANIFIE");
        return appointment;
    }

    private static Centre centre(Long id) {
        Centre centre = new Centre();
        centre.setId(id);
        return centre;
    }

    private static Creneau slot(Long id, Centre centre, int hour, int capacity) {
        Creneau slot = new Creneau();
        slot.setId(id);
        slot.setCentre(centre);
        slot.setDebut(LocalDateTime.of(2030, 1, 2, hour, 0));
        slot.setCapacite(capacity);
        return slot;
    }

    private static DonorIdentityProperties donorIdentity() {
        DonorIdentityProperties identity = new DonorIdentityProperties();
        identity.setDemoDonorSubject("donor");
        identity.setDemoDonorId(3L);
        return identity;
    }
}
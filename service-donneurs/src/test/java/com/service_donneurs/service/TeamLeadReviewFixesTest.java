package com.service_donneurs.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;

import com.service_donneurs.config.BloodRulesProperties;
import com.service_donneurs.config.DonorIdentityProperties;
import com.service_donneurs.dto.AjournementRequest;
import com.service_donneurs.dto.CreneauRequest;
import com.service_donneurs.dto.DonneurRequest;
import com.service_donneurs.model.Centre;
import com.service_donneurs.model.Creneau;
import com.service_donneurs.model.Donneur;
import com.service_donneurs.repository.AjournementRepository;
import com.service_donneurs.repository.CentreRepository;
import com.service_donneurs.repository.CreneauRepository;
import com.service_donneurs.repository.DonneurRepository;
import com.service_donneurs.repository.RendezVousRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TeamLeadReviewFixesTest {

    @Test
    void omittedFirstDonationFlagDefaultsToTrue() {
        DonneurRepository donneurRepository = mock(DonneurRepository.class);
        when(donneurRepository.findByCin("12345678")).thenReturn(Optional.empty());
        when(donneurRepository.save(any(Donneur.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        DonneurService service = new DonneurService(donneurRepository, donorIdentity(), passwordEncoder());

        service.create(new DonneurRequest(
                "12345678",
                "Ben Salem",
                "Amira",
                LocalDate.of(1995, 2, 10),
                60,
                "A_POS",
                "Tunis",
                null,
                null,
                "motdepasse"));

        verify(donneurRepository).save(org.mockito.ArgumentMatchers.argThat(
                donneur -> Boolean.TRUE.equals(donneur.getPremierDon())));
    }

    @Test
    void omittedFirstDonationFlagPreservesExistingValueOnUpdate() {
        DonneurRepository donneurRepository = mock(DonneurRepository.class);
        Donneur donneur = new Donneur();
        donneur.setId(1L);
        donneur.setPremierDon(true);
        when(donneurRepository.findById(1L)).thenReturn(Optional.of(donneur));
        when(donneurRepository.save(any(Donneur.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        DonneurService service = new DonneurService(donneurRepository, donorIdentity(), passwordEncoder());

        service.update(1L, new DonneurRequest(
                "12345678",
                "Ben Salem",
                "Amira",
                LocalDate.of(1995, 2, 10),
                60,
                "A_POS",
                "Tunis",
                null,
                null,
                null), "donor", "DONOR");

        verify(donneurRepository).save(org.mockito.ArgumentMatchers.argThat(
                updated -> Boolean.TRUE.equals(updated.getPremierDon())));
    }

    @Test
    void donorCannotUpdateAnotherDonorsRecord() {
        DonneurRepository donneurRepository = mock(DonneurRepository.class);
        Donneur donneur = new Donneur();
        donneur.setId(2L);
        when(donneurRepository.findById(2L)).thenReturn(Optional.of(donneur));
        DonneurService service = new DonneurService(donneurRepository, donorIdentity(), passwordEncoder());

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.update(2L, new DonneurRequest(
                        "12345678",
                        "Ben Salem",
                        "Amira",
                        LocalDate.of(1995, 2, 10),
                        60,
                        "A_POS",
                        "Tunis",
                        null,
                        null,
                        null), "donor", "DONOR"));

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
        verify(donneurRepository, never()).save(any());
    }

    @Test
    void staffCanUpdateAnotherDonorsRecord() {
        DonneurRepository donneurRepository = mock(DonneurRepository.class);
        Donneur donneur = new Donneur();
        donneur.setId(2L);
        when(donneurRepository.findById(2L)).thenReturn(Optional.of(donneur));
        when(donneurRepository.save(any(Donneur.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        DonneurService service = new DonneurService(donneurRepository, donorIdentity(), passwordEncoder());

        service.update(2L, new DonneurRequest(
                "12345678",
                "Ben Salem",
                "Amira",
                LocalDate.of(1995, 2, 10),
                60,
                "A_POS",
                "Tunis",
                null,
                null,
                null), "staff", "STAFF_CENTRE");

        verify(donneurRepository).save(donneur);
    }

    @Test
    void donorCannotDeleteAnotherDonorsRecord() {
        DonneurRepository donneurRepository = mock(DonneurRepository.class);
        Donneur donneur = new Donneur();
        donneur.setId(2L);
        when(donneurRepository.findById(2L)).thenReturn(Optional.of(donneur));
        DonneurService service = new DonneurService(donneurRepository, donorIdentity(), passwordEncoder());

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.delete(2L, "donor", "DONOR"));

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
        verify(donneurRepository, never()).delete(any(Donneur.class));
    }

    @Test
    void omittedSlotCapacityUsesConfiguredDefault() {
        CreneauRepository creneauRepository = mock(CreneauRepository.class);
        CentreRepository centreRepository = mock(CentreRepository.class);
        RendezVousRepository rendezVousRepository = mock(RendezVousRepository.class);
        BloodRulesProperties rules = new BloodRulesProperties();
        rules.setCreneauCapaciteDefaut(7);
        Centre centre = new Centre();
        centre.setId(3L);
        when(centreRepository.findById(3L)).thenReturn(Optional.of(centre));
        when(creneauRepository.save(any(Creneau.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        CreneauService service = new CreneauService(
                creneauRepository, centreRepository, rendezVousRepository, rules);
        var response = service.create(new CreneauRequest(
                3L,
                LocalDateTime.of(2026, 12, 1, 9, 0),
                LocalDateTime.of(2026, 12, 1, 10, 0),
                null));

        assertEquals(7, response.capacite());
    }

    @Test
    void ajournementRejectsEndDateBeforeStartDate() {
        AjournementRepository ajournementRepository = mock(AjournementRepository.class);
        DonneurRepository donneurRepository = mock(DonneurRepository.class);
        when(donneurRepository.findById(4L)).thenReturn(Optional.of(new Donneur()));
        AjournementService service = new AjournementService(
                ajournementRepository, donneurRepository, donorIdentity());

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.create(4L, new AjournementRequest(
                                4L,
                                "Repos médical",
                                LocalDate.of(2026, 12, 10),
                                LocalDate.of(2026, 12, 9)),
                        "STAFF_CENTRE"));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        verify(ajournementRepository, never()).save(any());
    }

    @Test
    void donorCannotCreateAnAjournement() {
        AjournementRepository ajournementRepository = mock(AjournementRepository.class);
        DonneurRepository donneurRepository = mock(DonneurRepository.class);
        AjournementService service = new AjournementService(
                ajournementRepository, donneurRepository, donorIdentity());

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.create(
                        1L,
                        new AjournementRequest(
                                1L,
                                "INFECTION",
                                LocalDate.of(2026, 12, 1),
                                LocalDate.of(2026, 12, 15)),
                        "DONOR"));

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
        verifyNoInteractions(donneurRepository, ajournementRepository);
    }

    private static DonorIdentityProperties donorIdentity() {
        DonorIdentityProperties identity = new DonorIdentityProperties();
        identity.setDemoDonorSubject("donor");
        identity.setDemoDonorId(1L);
        return identity;
    }

    private static PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}

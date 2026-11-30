package com.service_donneurs.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;

import com.service_donneurs.config.BloodRulesProperties;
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
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TeamLeadReviewFixesTest {

    @Test
    void omittedFirstDonationFlagDefaultsToTrue() {
        DonneurRepository donneurRepository = mock(DonneurRepository.class);
        when(donneurRepository.findByCin("12345678")).thenReturn(Optional.empty());
        when(donneurRepository.save(any(Donneur.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        DonneurService service = new DonneurService(donneurRepository);

        service.create(new DonneurRequest(
                "12345678",
                "Ben Salem",
                "Amira",
                LocalDate.of(1995, 2, 10),
                60,
                "A_POS",
                "Tunis",
                null,
                null));

        verify(donneurRepository).save(org.mockito.ArgumentMatchers.argThat(
                donneur -> Boolean.TRUE.equals(donneur.getPremierDon())));
    }

    @Test
    void omittedSlotCapacityUsesConfiguredDefault() {
        CreneauRepository creneauRepository = mock(CreneauRepository.class);
        CentreRepository centreRepository = mock(CentreRepository.class);
        BloodRulesProperties rules = new BloodRulesProperties();
        rules.setCreneauCapaciteDefaut(7);
        Centre centre = new Centre();
        centre.setId(3L);
        when(centreRepository.findById(3L)).thenReturn(Optional.of(centre));
        when(creneauRepository.save(any(Creneau.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        CreneauService service = new CreneauService(
                creneauRepository, centreRepository, rules);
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
                ajournementRepository, donneurRepository);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.create(new AjournementRequest(
                        4L,
                        "Repos médical",
                        LocalDate.of(2026, 12, 10),
                        LocalDate.of(2026, 12, 9))));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        verify(ajournementRepository, never()).save(any());
    }

    private static Centre centre(Long id) {
        Centre centre = new Centre();
        centre.setId(id);
        return centre;
    }
}

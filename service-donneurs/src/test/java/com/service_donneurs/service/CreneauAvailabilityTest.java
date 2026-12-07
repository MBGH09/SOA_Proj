package com.service_donneurs.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import com.service_donneurs.config.BloodRulesProperties;
import com.service_donneurs.model.Centre;
import com.service_donneurs.model.Creneau;
import com.service_donneurs.repository.CentreRepository;
import com.service_donneurs.repository.CreneauRepository;
import com.service_donneurs.repository.RendezVousRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CreneauAvailabilityTest {

    @Test
    void listsOnlySlotsWithRemainingCapacityAndReturnsTheCount() {
        CreneauRepository creneauRepository = mock(CreneauRepository.class);
        CentreRepository centreRepository = mock(CentreRepository.class);
        RendezVousRepository rendezVousRepository = mock(RendezVousRepository.class);
        when(centreRepository.existsById(7L)).thenReturn(true);

        Creneau full = slot(10L, 2);
        Creneau available = slot(11L, 4);
        when(creneauRepository
                .findByCentreIdAndDebutGreaterThanEqualAndDebutLessThanAndFinAfterOrderByDebutAsc(
                        eq(7L), any(LocalDateTime.class), any(LocalDateTime.class),
                        any(LocalDateTime.class)))
                .thenReturn(List.of(full, available));
        when(rendezVousRepository.countByCreneauIdAndStatut(10L, "PLANIFIE"))
                .thenReturn(2L);
        when(rendezVousRepository.countByCreneauIdAndStatut(11L, "PLANIFIE"))
                .thenReturn(1L);

        CreneauService service = new CreneauService(
                creneauRepository,
                centreRepository,
                rendezVousRepository,
                new BloodRulesProperties());

        var result = service.getOpenByCentreAndDate(7L, LocalDate.now().plusDays(1));

        assertEquals(1, result.size());
        assertEquals(3, result.get(0).placesRestantes());
        verify(creneauRepository)
                .findByCentreIdAndDebutGreaterThanEqualAndDebutLessThanAndFinAfterOrderByDebutAsc(
                        eq(7L), any(LocalDateTime.class), any(LocalDateTime.class),
                        any(LocalDateTime.class));
    }

    @Test
    void missingCentreReturnsNotFound() {
        CentreRepository centreRepository = mock(CentreRepository.class);
        when(centreRepository.existsById(99L)).thenReturn(false);
        CreneauService service = new CreneauService(
                mock(CreneauRepository.class),
                centreRepository,
                mock(RendezVousRepository.class),
                new BloodRulesProperties());

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.getOpenByCentreAndDate(99L, LocalDate.now()));

        assertEquals(HttpStatus.NOT_FOUND, exception.getStatusCode());
    }

    private static Creneau slot(Long id, int capacity) {
        Creneau creneau = new Creneau();
        creneau.setId(id);
        creneau.setCapacite(capacity);
        Centre centre = new Centre();
        centre.setId(7L);
        creneau.setCentre(centre);
        return creneau;
    }
}

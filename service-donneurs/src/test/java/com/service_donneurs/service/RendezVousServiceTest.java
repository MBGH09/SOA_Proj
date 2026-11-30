package com.service_donneurs.service;

import com.service_donneurs.dto.RendezVousRequest;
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
                        ajournementRepository);

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.create(
                                new RendezVousRequest(
                                        9L,
                                        1L,
                                        5L,
                                        "EN_LIGNE")));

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
}
package com.service_donneurs.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.service_donneurs.client.DonStockGrpcClient;
import com.service_donneurs.config.BloodRulesProperties;
import com.service_donneurs.config.DonorIdentityProperties;
import com.service_donneurs.dto.EtapeDonResponse;
import com.service_donneurs.model.Don;
import com.service_donneurs.model.EtapeDon;
import com.service_donneurs.model.EtapeDonType;
import com.service_donneurs.repository.AjournementRepository;
import com.service_donneurs.repository.CentreRepository;
import com.service_donneurs.repository.DonRepository;
import com.service_donneurs.repository.DonneurRepository;
import com.service_donneurs.repository.EtapeDonRepository;
import com.service_donneurs.repository.RendezVousRepository;

class DonServiceEtapeTest {

    @Test
    void staffCanReadChronologicalStepHistory() {
        DonRepository donRepository = mock(DonRepository.class);
        EtapeDonRepository etapeRepository = mock(EtapeDonRepository.class);
        Don don = new Don();
        don.setId(5L);
        when(donRepository.findById(5L)).thenReturn(Optional.of(don));

        LocalDateTime dateHeure = LocalDateTime.of(2026, 12, 1, 10, 0);
        EtapeDon step = new EtapeDon();
        step.setEtape(EtapeDonType.PRELEVEMENT);
        step.setDateHeure(dateHeure);
        step.setDonnees("{\"volumeMl\":450}");
        when(etapeRepository.findByDon_IdOrderByDateHeureAsc(5L))
                .thenReturn(List.of(step));

        List<EtapeDonResponse> history = service(donRepository, etapeRepository)
                .getEtapes(5L, "STAFF_CENTRE");

        assertEquals(1, history.size());
        assertEquals(EtapeDonType.PRELEVEMENT, history.get(0).etape());
        assertEquals(dateHeure, history.get(0).dateHeure());
        assertEquals("{\"volumeMl\":450}", history.get(0).donnees());
        verify(etapeRepository).findByDon_IdOrderByDateHeureAsc(5L);
    }

    @Test
    void donorCannotReadMedicalStepHistory() {
        DonRepository donRepository = mock(DonRepository.class);
        EtapeDonRepository etapeRepository = mock(EtapeDonRepository.class);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service(donRepository, etapeRepository).getEtapes(5L, "DONOR"));

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
        verifyNoInteractions(donRepository, etapeRepository);
    }

    @Test
    void missingDonationReturnsNotFoundWithoutQueryingSteps() {
        DonRepository donRepository = mock(DonRepository.class);
        EtapeDonRepository etapeRepository = mock(EtapeDonRepository.class);
        when(donRepository.findById(99L)).thenReturn(Optional.empty());

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service(donRepository, etapeRepository)
                        .getEtapes(99L, "ADMIN"));

        assertEquals(HttpStatus.NOT_FOUND, exception.getStatusCode());
        verifyNoInteractions(etapeRepository);
    }

    private static DonService service(
            DonRepository donRepository,
            EtapeDonRepository etapeRepository) {
        return new DonService(
                donRepository,
                etapeRepository,
                mock(DonneurRepository.class),
                mock(CentreRepository.class),
                mock(RendezVousRepository.class),
                mock(EligibilityService.class),
                mock(AjournementRepository.class),
                new BloodRulesProperties(),
                mock(DonStockGrpcClient.class),
                mock(DonorIdentityProperties.class));
    }
}

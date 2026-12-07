package com.service_donneurs.service;

import java.time.LocalDateTime;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.service_donneurs.client.DonStockGrpcClient;
import com.service_donneurs.config.BloodRulesProperties;
import com.service_donneurs.config.DonorIdentityProperties;
import com.service_donneurs.dto.DonStartRequest;
import com.service_donneurs.dto.ReposRequest;
import com.service_donneurs.model.Don;
import com.service_donneurs.model.EtapeDon;
import com.service_donneurs.model.EtapeDonType;
import com.service_donneurs.model.Donneur;
import com.service_donneurs.model.StatutSynchro;
import com.service_donneurs.model.CertificatStatut;
import com.service_donneurs.repository.AjournementRepository;
import com.service_donneurs.repository.CentreRepository;
import com.service_donneurs.repository.DonRepository;
import com.service_donneurs.repository.DonneurRepository;
import com.service_donneurs.repository.EtapeDonRepository;
import com.service_donneurs.repository.RendezVousRepository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class DonServiceRestTest {

    @Test
    void startDonationRequiresAValidCinAndRequiredIds() {
        DonRepository donRepository = mock(DonRepository.class);
        DonneurRepository donneurRepository = mock(DonneurRepository.class);
        CentreRepository centreRepository = mock(CentreRepository.class);
        RendezVousRepository rendezVousRepository = mock(RendezVousRepository.class);
        EtapeDonRepository etapeDonRepository = mock(EtapeDonRepository.class);
        DonService service = new DonService(
                donRepository,
                etapeDonRepository,
                donneurRepository,
                centreRepository,
                rendezVousRepository,
                mock(EligibilityService.class),
                mock(AjournementRepository.class),
                new BloodRulesProperties(),
                mock(DonStockGrpcClient.class),
                mock(DonorIdentityProperties.class));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.startDon(new DonStartRequest(3L, 1L, null, null, null)));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        verifyNoInteractions(
                donRepository,
                donneurRepository,
                centreRepository,
                rendezVousRepository,
                etapeDonRepository);
    }

    @Test
    void declaredRestDurationCannotReplaceElapsedServerTime() {
        DonRepository donRepository = mock(DonRepository.class);
        EtapeDonRepository etapeDonRepository = mock(EtapeDonRepository.class);
        Don don = new Don();
        don.setId(12L);
        don.setEtape(EtapeDonType.PRELEVEMENT);
        when(donRepository.findById(12L)).thenReturn(Optional.of(don));

        EtapeDon prelevement = new EtapeDon();
        prelevement.setDateHeure(LocalDateTime.now().minusMinutes(15).plusSeconds(1));
        when(etapeDonRepository.findFirstByDon_IdAndEtapeOrderByDateHeureDesc(
                12L,
                EtapeDonType.PRELEVEMENT))
                .thenReturn(Optional.of(prelevement));

        BloodRulesProperties rules = new BloodRulesProperties();
        rules.setReposMinMinutes(15);
        DonService service = new DonService(
                donRepository,
                etapeDonRepository,
                mock(DonneurRepository.class),
                mock(CentreRepository.class),
                mock(RendezVousRepository.class),
                mock(EligibilityService.class),
                mock(AjournementRepository.class),
                rules,
                mock(DonStockGrpcClient.class),
                mock(DonorIdentityProperties.class));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.repos(12L, new ReposRequest(15)));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
        verify(etapeDonRepository, never()).save(org.mockito.ArgumentMatchers.any(EtapeDon.class));
        verify(donRepository, never()).save(don);
    }

    @Test
    void restCanFinishOnceTheRecordedCollectionHasElapsedTheMinimum() {
        DonRepository donRepository = mock(DonRepository.class);
        EtapeDonRepository etapeDonRepository = mock(EtapeDonRepository.class);
        Don don = new Don();
        don.setId(13L);
        don.setEtape(EtapeDonType.PRELEVEMENT);
        don.setDonneur(new Donneur());
        don.setStatutSynchro(StatutSynchro.A_SYNCHRONISER);
        don.setCertificatStatut(CertificatStatut.A_EMETTRE);
        when(donRepository.findById(13L)).thenReturn(Optional.of(don));
        when(donRepository.save(don)).thenReturn(don);

        EtapeDon prelevement = new EtapeDon();
        prelevement.setDateHeure(LocalDateTime.now().minusMinutes(15).minusSeconds(2));
        when(etapeDonRepository.findFirstByDon_IdAndEtapeOrderByDateHeureDesc(
                13L,
                EtapeDonType.PRELEVEMENT))
                .thenReturn(Optional.of(prelevement));
        when(etapeDonRepository.save(org.mockito.ArgumentMatchers.any(EtapeDon.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        BloodRulesProperties rules = new BloodRulesProperties();
        rules.setReposMinMinutes(15);
        DonService service = new DonService(
                donRepository,
                etapeDonRepository,
                mock(DonneurRepository.class),
                mock(CentreRepository.class),
                mock(RendezVousRepository.class),
                mock(EligibilityService.class),
                mock(AjournementRepository.class),
                rules,
                mock(DonStockGrpcClient.class),
                mock(DonorIdentityProperties.class));

        Don completed = service.repos(13L, new ReposRequest(0));

        assertEquals(EtapeDonType.TERMINE, completed.getEtape());
        org.mockito.ArgumentCaptor<EtapeDon> savedStep =
                org.mockito.ArgumentCaptor.forClass(EtapeDon.class);
        verify(etapeDonRepository).save(savedStep.capture());
        assertEquals(EtapeDonType.REPOS, savedStep.getValue().getEtape());
        assertTrue(savedStep.getValue().getDonnees().contains("Repos=15"));
    }
}

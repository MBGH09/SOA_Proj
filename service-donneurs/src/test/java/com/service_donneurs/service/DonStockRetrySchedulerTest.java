package com.service_donneurs.service;

import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.service_donneurs.model.CertificatStatut;
import com.service_donneurs.model.EtapeDonType;
import com.service_donneurs.model.StatutSynchro;
import com.service_donneurs.repository.DonRepository;

class DonStockRetrySchedulerTest {

    @Test
    void retriesPendingSynchronizationAndCertificatesIndependently() {
        DonRepository repository = mock(DonRepository.class);
        DonService donService = mock(DonService.class);
        when(repository.findIdsForSynchronizationRetry(
                eq(StatutSynchro.A_SYNCHRONISER),
                anyCollection()))
                .thenReturn(List.of(1L, 2L));
        when(repository.findIdsForCertificateRetry(
                EtapeDonType.TERMINE,
                StatutSynchro.SYNCHRONISE,
                CertificatStatut.A_EMETTRE))
                .thenReturn(List.of(3L));
        doThrow(new IllegalStateException("temporary failure"))
                .when(donService).retryPrelevementSynchronization(1L);

        new DonStockRetryScheduler(repository, donService).retryPendingOperations();

        verify(donService).retryPrelevementSynchronization(1L);
        verify(donService).retryPrelevementSynchronization(2L);
        verify(donService).retryCertificat(3L);
    }
}

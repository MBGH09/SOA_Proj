package com.service_donneurs.service;

import java.util.EnumSet;
import java.util.List;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.service_donneurs.model.CertificatStatut;
import com.service_donneurs.model.EtapeDonType;
import com.service_donneurs.model.StatutSynchro;
import com.service_donneurs.repository.DonRepository;

@Component
public class DonStockRetryScheduler {

    private static final Logger log = LoggerFactory.getLogger(DonStockRetryScheduler.class);

    private final DonRepository donRepository;
    private final DonService donService;

    public DonStockRetryScheduler(DonRepository donRepository, DonService donService) {
        this.donRepository = donRepository;
        this.donService = donService;
    }

    @Scheduled(fixedDelayString = "#{${blood.retry-jobs-interval-sec:60} * 1000}")
    public void retryPendingOperations() {
        List<Long> pendingDonations = donRepository.findIdsForSynchronizationRetry(
                StatutSynchro.A_SYNCHRONISER,
                EnumSet.of(EtapeDonType.PRELEVEMENT, EtapeDonType.TERMINE));
        pendingDonations.forEach(donId -> retry(
                "prelevement synchronization",
                donId,
                donService::retryPrelevementSynchronization));

        List<Long> pendingCertificates = donRepository.findIdsForCertificateRetry(
                EtapeDonType.TERMINE,
                StatutSynchro.SYNCHRONISE,
                CertificatStatut.A_EMETTRE);
        pendingCertificates.forEach(donId -> retry(
                "certificate issuance",
                donId,
                donService::retryCertificat));
    }

    private void retry(String operation, Long donId, Consumer<Long> retryOperation) {
        try {
            retryOperation.accept(donId);
        } catch (RuntimeException exception) {
            log.error("Retry of {} failed for donation {}", operation, donId, exception);
        }
    }
}

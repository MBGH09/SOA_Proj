package com.service_donneurs.service;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.service_donneurs.model.CertificatStatut;
import com.service_donneurs.model.Don;
import com.service_donneurs.model.EtapeDonType;
import com.service_donneurs.model.StatutSynchro;
import com.service_donneurs.repository.DonRepository;

import io.grpc.StatusRuntimeException;

@Component
public class DonRetryJob {

    private static final Logger log = LoggerFactory.getLogger(DonRetryJob.class);

    private static final List<EtapeDonType> ETAPES_AVEC_PRELEVEMENT =
            List.of(EtapeDonType.PRELEVEMENT, EtapeDonType.TERMINE);

    private final DonRepository donRepository;
    private final DonService donService;

    public DonRetryJob(DonRepository donRepository, DonService donService) {
        this.donRepository = donRepository;
        this.donService = donService;
    }

    @Scheduled(fixedDelayString = "#{${blood.retry-jobs-interval-sec:60} * 1000}")
    public void retryPendingDonations() {
        List<Long> pendingSynchronizationIds = donRepository
                .findByStatutSynchroAndEtapeIn(
                        StatutSynchro.A_SYNCHRONISER,
                        ETAPES_AVEC_PRELEVEMENT)
                .stream()
                .map(Don::getId)
                .toList();

        for (Long donId : pendingSynchronizationIds) {
            try {
                donService.retryPrelevementSynchronization(donId);
            } catch (StatusRuntimeException | IllegalStateException exception) {
                log.error("Could not retry prélèvement synchronization for don {}", donId, exception);
            }
        }

        List<Long> pendingCertificateIds = donRepository
                .findByEtapeAndStatutSynchroAndCertificatStatut(
                        EtapeDonType.TERMINE,
                        StatutSynchro.SYNCHRONISE,
                        CertificatStatut.A_EMETTRE)
                .stream()
                .map(Don::getId)
                .toList();

        for (Long donId : pendingCertificateIds) {
            try {
                donService.retryCertificat(donId);
            } catch (StatusRuntimeException | IllegalStateException exception) {
                log.error("Could not retry certificate issue for don {}", donId, exception);
            }
        }
    }
}

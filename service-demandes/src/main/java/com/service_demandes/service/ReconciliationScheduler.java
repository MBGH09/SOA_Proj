package com.service_demandes.service;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Déclencheur périodique du {@link ReconciliationJob}.
 *
 * <p>Isolé dans son propre bean pour que les tests puissent désactiver la
 * planification ({@code demandes.scheduling-enabled=false}) tout en gardant
 * le job injectable et appelable manuellement.</p>
 */
@Component
@ConditionalOnProperty(
        prefix = "demandes",
        name = "scheduling-enabled",
        havingValue = "true",
        matchIfMissing = true)
public class ReconciliationScheduler {

    private final ReconciliationJob reconciliationJob;

    public ReconciliationScheduler(ReconciliationJob reconciliationJob) {
        this.reconciliationJob = reconciliationJob;
    }

    /**
     * Intervalle défini par {@code demandes.retry-jobs-interval-sec}
     * ({@code RETRY_JOBS_INTERVAL_SEC}), en secondes.
     */
    @Scheduled(fixedDelayString = "#{${demandes.retry-jobs-interval-sec:60} * 1000L}")
    public void reconcilier() {
        reconciliationJob.reconcilier();
    }
}

package tn.iit.blood.service_don_stock.scheduler;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tn.iit.blood.donstock.soap.client.DemanderApprovisionnementResponse;
import tn.iit.blood.donstock.v1.StatutReservation;
import tn.iit.blood.service_don_stock.event.StockChangeEvent;
import tn.iit.blood.service_don_stock.model.Lieu;
import tn.iit.blood.service_don_stock.model.Reservation;
import tn.iit.blood.service_don_stock.model.ReservationStatuts;
import tn.iit.blood.service_don_stock.model.StockNiveau;
import tn.iit.blood.service_don_stock.repository.LieuRepository;
import tn.iit.blood.service_don_stock.repository.ReservationRepository;
import tn.iit.blood.service_don_stock.repository.StockNiveauRepository;
import tn.iit.blood.service_don_stock.soap.CntsWebServiceClient;
import tn.iit.blood.service_don_stock.soap.StockInsuffisantException;

import java.util.ArrayList;
import java.util.List;

/**
 * S4-05 — Retry job for EN_ATTENTE_CONFIRMATION reservations.
 *
 * Runs every RETRY_JOBS_INTERVAL_SEC (default 60 s).
 * Re-sends SOAP demanderApprovisionnement for each reservation that could not
 * reach the CNTS service when it was first created.
 * The SOAP call is idempotent via demandeId (gap 5): sending the same
 * demandeId twice returns the same reference from the CNTS service.
 *
 * No transaction (and therefore no DB lock) is open during the SOAP call:
 * each row is updated in its own short transaction afterwards.
 */
@Component
public class RetryConfirmerJob {

    private static final Logger log = LoggerFactory.getLogger(RetryConfirmerJob.class);

    private final ReservationRepository     reservationRepo;
    private final StockNiveauRepository     stockRepo;
    private final LieuRepository            lieuRepo;
    private final CntsWebServiceClient      cntsClient;
    private final ApplicationEventPublisher eventPublisher;
    private final TransactionTemplate       txTemplate;

    @Value("${app.retry-jobs-interval-sec:60}")
    private long retryIntervalSec;

    public RetryConfirmerJob(ReservationRepository reservationRepo,
                             StockNiveauRepository stockRepo,
                             LieuRepository lieuRepo,
                             CntsWebServiceClient cntsClient,
                             ApplicationEventPublisher eventPublisher,
                             PlatformTransactionManager txManager) {
        this.reservationRepo = reservationRepo;
        this.stockRepo        = stockRepo;
        this.lieuRepo         = lieuRepo;
        this.cntsClient       = cntsClient;
        this.eventPublisher   = eventPublisher;
        this.txTemplate       = new TransactionTemplate(txManager);
    }

    @Scheduled(fixedDelayString = "${app.retry-jobs-interval-sec:60}000")
    public void run() {
        // Legacy A_CONFIRMER rows (created before the status was aligned with
        // the proto) are picked up too, so a deploy never loses an order.
        List<Reservation> pending = reservationRepo.findByStatutIn(ReservationStatuts.EN_ATTENTE_VALUES);
        if (pending.isEmpty()) return;

        log.info("RetryConfirmerJob: retrying {} {} reservation(s)",
                pending.size(), ReservationStatuts.EN_ATTENTE_CONFIRMATION);

        for (Reservation r : pending) {
            Lieu lieu = lieuRepo.findById(r.getLieuId()).orElse(null);
            if (lieu == null) {
                log.warn("Lieu {} not found for reservation {}, skipping", r.getLieuId(), r.getDemandeId());
                continue;
            }

            DemanderApprovisionnementResponse soapResp;
            try {
                soapResp = cntsClient.demanderApprovisionnement(
                        lieu.getId(),
                        lieu.getRegion(),
                        r.getGroupeSanguin(),
                        r.getComposant(),
                        r.getQuantite(),
                        "NORMALE",   // urgence not stored on the reservation; use NORMALE for retries
                        r.getDemandeId());
            } catch (StockInsuffisantException e) {
                // A concurrent call for the same demandeId may have received the accepted
                // answer (the CNTS persists accepted orders). Only record the shortage
                // while the row is still pending, so it cannot overwrite a confirmation (R18).
                boolean[] markedShortage = {false};
                txTemplate.executeWithoutResult(status -> markedShortage[0] =
                        reservationRepo.compareAndSetStatut(
                                r.getDemandeId(),
                                ReservationStatuts.EN_ATTENTE_VALUES,
                                StatutReservation.STOCK_INSUFFISANT_PARTOUT.name()) == 1);
                if (markedShortage[0]) {
                    log.warn("RetryConfirmerJob: stock insuffisant for demande {}", r.getDemandeId());
                } else {
                    log.info("RetryConfirmerJob: demande {} was confirmed by a concurrent call; "
                            + "keeping the confirmation instead of the shortage answer", r.getDemandeId());
                }
                continue;
            } catch (Exception e) {
                // Still unavailable — will retry next cycle, status unchanged.
                log.warn("RetryConfirmerJob: CNTS still unavailable for demande {}: {}",
                        r.getDemandeId(), e.getMessage());
                continue;
            }

            // Claim the row before touching stock: the initial caller may still be
            // inside its first SOAP call, and both answers are idempotent at the CNTS
            // (R18). Only the winner of this atomic transition adds en_transit.
            boolean[] claimed = {false};
            txTemplate.executeWithoutResult(status -> {
                claimed[0] = reservationRepo.compareAndSetStatut(
                        r.getDemandeId(),
                        ReservationStatuts.CONFIRMABLE_VALUES,
                        StatutReservation.APPROVISIONNEMENT_COMMANDE.name(),
                        soapResp.getReference(),
                        soapResp.getCentreSource(),
                        soapResp.getDelaiMinutes()) == 1;
                if (!claimed[0]) {
                    return;
                }

                // Increase en_transit at the hospital place
                List<StockNiveau> changed = new ArrayList<>();
                stockRepo.findByKeyForUpdate(lieu.getId(), r.getGroupeSanguin(), r.getComposant())
                        .ifPresent(stock -> {
                            stock.setEnTransit(stock.getEnTransit() + r.getQuantite());
                            stockRepo.save(stock);
                            changed.add(stock);
                        });

                // Publish inside the transaction so @TransactionalEventListener(AFTER_COMMIT)
                // fires after this commit, not dropped because no transaction is active.
                if (!changed.isEmpty()) {
                    eventPublisher.publishEvent(new StockChangeEvent(this, changed));
                }
            });

            if (!claimed[0]) {
                log.info("RetryConfirmerJob: demande {} was already confirmed or delivered by a "
                        + "concurrent call, skipping transit increment", r.getDemandeId());
                continue;
            }
            log.info("RetryConfirmerJob: demande {} confirmed → ref={} source={}",
                    r.getDemandeId(), soapResp.getReference(), soapResp.getCentreSource());
        }
    }
}

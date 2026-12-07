package tn.iit.blood.service_don_stock.grpc;

import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import net.devh.boot.grpc.server.service.GrpcService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tn.iit.blood.donstock.v1.*;
import tn.iit.blood.service_don_stock.event.StockChangeEvent;
import tn.iit.blood.service_don_stock.model.*;
import tn.iit.blood.service_don_stock.repository.*;
import tn.iit.blood.service_don_stock.service.CentreResolver;
import tn.iit.blood.service_don_stock.service.StockDestinationUnavailableException;
import tn.iit.blood.service_don_stock.soap.*;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

/**
 * gRPC service implementation — all 5 RPCs.
 *
 * S4-04/05 — VerifierEtReserver  (local path + central SOAP path)
 * S4-07    — EnregistrerPrelevement
 * S4-09    — ConsulterReservation, DelivrerCertificat
 * S4-10    — SuivreNiveauxStock (server streaming)
 * S4-12    — SOAP client (CntsWebServiceClient) fully wired.
 *
 * SOAP calls are NEVER made inside a database transaction.  Each DB step that
 * takes a SELECT FOR UPDATE lock is committed in its own short transaction
 * before the SOAP call starts (guide S4-04/S4-05, defense question 599).
 */
@GrpcService
public class DonStockGrpcService extends DonStockServiceGrpc.DonStockServiceImplBase {

    private static final Logger log = LoggerFactory.getLogger(DonStockGrpcService.class);

    private static final String[] ALL_COMPOSANTS = {"CGR", "PLASMA", "PLAQUETTES"};

    private final LieuRepository            lieuRepo;
    private final StockNiveauRepository     stockRepo;
    private final ReservationRepository     reservationRepo;
    private final PrelevementRepository     prelevementRepo;
    private final StockStreamRegistry       streamRegistry;
    private final ApplicationEventPublisher eventPublisher;
    private final CntsWebServiceClient      cntsClient;
    private final CentreResolver            centreResolver;
    /** Null in pure unit tests: callbacks there run without a transaction manager. */
    private final TransactionTemplate       txTemplate;

    @Value("${app.volume-prelevement-ml:450}")
    private int volumePrelevementMl = 450; // default also covers unit tests that don't inject @Value

    @Autowired
    public DonStockGrpcService(LieuRepository lieuRepo,
                               StockNiveauRepository stockRepo,
                               ReservationRepository reservationRepo,
                               PrelevementRepository prelevementRepo,
                               StockStreamRegistry streamRegistry,
                               ApplicationEventPublisher eventPublisher,
                               CntsWebServiceClient cntsClient,
                               CentreResolver centreResolver,
                               PlatformTransactionManager txManager) {
        this.lieuRepo        = lieuRepo;
        this.stockRepo       = stockRepo;
        this.reservationRepo = reservationRepo;
        this.prelevementRepo = prelevementRepo;
        this.streamRegistry  = streamRegistry;
        this.eventPublisher  = eventPublisher;
        this.cntsClient      = cntsClient;
        this.centreResolver  = centreResolver;
        this.txTemplate      = new TransactionTemplate(txManager);
    }

    /** Constructor for pure unit tests (no Spring context / transaction manager). */
    public DonStockGrpcService(LieuRepository lieuRepo,
                        StockNiveauRepository stockRepo,
                        ReservationRepository reservationRepo,
                        PrelevementRepository prelevementRepo,
                        StockStreamRegistry streamRegistry,
                        ApplicationEventPublisher eventPublisher,
                        CntsWebServiceClient cntsClient,
                        CentreResolver centreResolver) {
        this.lieuRepo        = lieuRepo;
        this.stockRepo       = stockRepo;
        this.reservationRepo = reservationRepo;
        this.prelevementRepo = prelevementRepo;
        this.streamRegistry  = streamRegistry;
        this.eventPublisher  = eventPublisher;
        this.cntsClient      = cntsClient;
        this.centreResolver  = centreResolver;
        this.txTemplate      = null;
    }

    /** Package-private — used by unit tests that cannot inject @Value. */
    void setVolumePrelevementMl(int v) { this.volumePrelevementMl = v; }

    /** Runs one short DB unit of work; no lock survives the callback. */
    private <T> T inTransaction(Supplier<T> work) {
        return txTemplate == null ? work.get() : txTemplate.execute(status -> work.get());
    }

    // =================================================================
    // S4-04 / S4-05 — VerifierEtReserver
    // =================================================================

    @Override
    public void verifierEtReserver(VerifierEtReserverRequest request,
                                   StreamObserver<VerifierEtReserverResponse> responseObserver) {
        try {
            // --- Validation ---
            if (request.getQuantite() < 1) {
                responseObserver.onError(Status.INVALID_ARGUMENT
                        .withDescription("quantite must be >= 1").asRuntimeException());
                return;
            }
            if (request.getGroupeSanguin() == GroupeSanguin.GROUPE_SANGUIN_UNSPECIFIED
                    || request.getGroupeSanguin() == GroupeSanguin.UNRECOGNIZED) {
                responseObserver.onError(Status.INVALID_ARGUMENT
                        .withDescription("groupe_sanguin must be a known value").asRuntimeException());
                return;
            }
            if (request.getComposant() == Composant.COMPOSANT_UNSPECIFIED
                    || request.getComposant() == Composant.UNRECOGNIZED) {
                responseObserver.onError(Status.INVALID_ARGUMENT
                        .withDescription("composant must be a known value").asRuntimeException());
                return;
            }
            if (request.getUrgence() == Urgence.URGENCE_UNSPECIFIED
                    || request.getUrgence() == Urgence.UNRECOGNIZED) {
                responseObserver.onError(Status.INVALID_ARGUMENT
                        .withDescription("urgence must be a known value").asRuntimeException());
                return;
            }

            // --- Idempotency (before lieu lookup to short-circuit early) ---
            Optional<Reservation> existing = reservationRepo.findByDemandeId(request.getDemandeId());
            if (existing.isPresent()) {
                responseObserver.onNext(toVerifierResponse(existing.get()));
                responseObserver.onCompleted();
                return;
            }

            Lieu lieu = lieuRepo.findById(request.getLieuId()).orElse(null);
            if (lieu == null) {
                responseObserver.onError(Status.NOT_FOUND
                        .withDescription("lieu " + request.getLieuId() + " not found")
                        .asRuntimeException());
                return;
            }

            // --- Local path (S4-04) — one transaction, FOR UPDATE lock released on commit ---
            if (lieu.isStockLocal()) {
                Reservation local;
                try {
                    local = inTransaction(() -> tryReserveLocally(request, lieu.getId()));
                } catch (DataIntegrityViolationException duplicateInsert) {
                    // A concurrent first call stored this demande first; its stock
                    // reservation is the one that stands (ours rolled back).
                    answerStoredReservation(request.getDemandeId(), duplicateInsert, responseObserver);
                    return;
                }
                if (local != null) {
                    responseObserver.onNext(toVerifierResponse(local));
                    responseObserver.onCompleted();
                    return;
                }
                // Local stock insufficient — fall through to central path with no lock held.
            }

            // --- Persist the pending reservation before the SOAP call (no transaction stays open) ---
            // Two concurrent first calls can both miss the idempotency lookup above and then
            // race on the unique demande_id; the loser answers with the winner's row instead
            // of INTERNAL (R18).
            Reservation pending;
            try {
                pending = inTransaction(() -> {
                    Reservation r = buildReservation(request, lieu.getId());
                    r.setStatut(ReservationStatuts.EN_ATTENTE_CONFIRMATION);
                    return reservationRepo.save(r);
                });
            } catch (DataIntegrityViolationException duplicateInsert) {
                answerStoredReservation(request.getDemandeId(), duplicateInsert, responseObserver);
                return;
            }

            tn.iit.blood.donstock.soap.client.DemanderApprovisionnementResponse soapResp;
            try {
                soapResp = cntsClient.demanderApprovisionnement(
                        lieu.getId(),
                        lieu.getRegion(),
                        request.getGroupeSanguin().name(),
                        request.getComposant().name(),
                        request.getQuantite(),
                        request.getUrgence().name(),
                        request.getDemandeId());
            } catch (DemandeInvalideException e) {
                // R10 — the central system rejected an unknown group/component.
                // This is a client error, not a shortage and not a transient failure.
                // Drop the pending row: retrying an invalid request can never succeed,
                // and the retry job must not loop on it forever.
                inTransaction(() -> reservationRepo.deletePending(
                        pending.getDemandeId(), ReservationStatuts.EN_ATTENTE_VALUES));
                responseObserver.onError(Status.INVALID_ARGUMENT
                        .withDescription(e.getMessage()).asRuntimeException());
                return;
            } catch (StockInsuffisantException e) {
                // A concurrent call for the same demandeId may have received the
                // accepted answer while this one received the shortage answer (the
                // CNTS persists accepted orders). Only mark the shortage while the
                // row is still pending, otherwise the stale shortage would overwrite
                // the recorded confirmation (R18).
                boolean markedShortage = inTransaction(() -> reservationRepo.compareAndSetStatut(
                        pending.getDemandeId(),
                        ReservationStatuts.EN_ATTENTE_VALUES,
                        StatutReservation.STOCK_INSUFFISANT_PARTOUT.name()) == 1);
                if (markedShortage) {
                    log.warn("Stock insuffisant partout for demande {}", request.getDemandeId());
                } else {
                    // The row was confirmed by the overlapping caller: its accepted
                    // answer is the one that stands, so answer with the stored state.
                    Optional<Reservation> stored =
                            reservationRepo.findByDemandeId(pending.getDemandeId());
                    if (stored.isPresent()
                            && !ReservationStatuts.EN_ATTENTE_VALUES.contains(stored.get().getStatut())
                            && !StatutReservation.STOCK_INSUFFISANT_PARTOUT.name()
                                    .equals(stored.get().getStatut())) {
                        log.info("Demande {} was confirmed concurrently; answering with the stored order",
                                request.getDemandeId());
                        responseObserver.onNext(toVerifierResponse(stored.get()));
                        responseObserver.onCompleted();
                        return;
                    }
                }

                responseObserver.onNext(VerifierEtReserverResponse.newBuilder()
                        .setStatut(StatutReservation.STOCK_INSUFFISANT_PARTOUT)
                        .build());
                responseObserver.onCompleted();
                return;
            } catch (Exception e) {
                // CNTS down or circuit open — pending row is already EN_ATTENTE_CONFIRMATION
                // and RetryConfirmerJob will re-send it with the same demandeId.
                log.warn("CNTS unavailable for demande {}, stored as {}: {}",
                        request.getDemandeId(), ReservationStatuts.EN_ATTENTE_CONFIRMATION, e.getMessage());
                responseObserver.onError(Status.UNAVAILABLE
                        .withDescription("CNTS service unavailable; order stored for retry")
                        .asRuntimeException());
                return;
            }

            // --- Second short transaction: claim the confirmation and increase en_transit ---
            // The row was stored as EN_ATTENTE_CONFIRMATION before the SOAP call, so
            // RetryConfirmerJob may have resent the same demandeId while this call was
            // still running. Both answers are idempotent at the CNTS (R18), but only the
            // caller that wins this atomic transition may add transit stock, otherwise
            // two success paths would create phantom pouches.
            inTransaction(() -> {
                int claimed = reservationRepo.compareAndSetStatut(
                        pending.getDemandeId(),
                        ReservationStatuts.CONFIRMABLE_VALUES,
                        StatutReservation.APPROVISIONNEMENT_COMMANDE.name(),
                        soapResp.getReference(),
                        soapResp.getCentreSource(),
                        soapResp.getDelaiMinutes());
                if (claimed == 0) {
                    log.info("Reservation {} was already confirmed by a concurrent retry; "
                            + "skipping transit stock increment", pending.getDemandeId());
                    return null;
                }

                List<StockNiveau> changed = new ArrayList<>();
                stockRepo.findByKeyForUpdate(lieu.getId(),
                        request.getGroupeSanguin().name(),
                        request.getComposant().name())
                        .ifPresent(stock -> {
                            stock.setEnTransit(stock.getEnTransit() + request.getQuantite());
                            stockRepo.save(stock);
                            changed.add(stock);
                        });
                if (!changed.isEmpty()) {
                    publishStockChange(changed);
                }
                return null;
            });

            log.info("Central order placed for demande {} via {}: ref={}",
                    request.getDemandeId(), soapResp.getCentreSource(), soapResp.getReference());
            responseObserver.onNext(VerifierEtReserverResponse.newBuilder()
                    .setStatut(StatutReservation.APPROVISIONNEMENT_COMMANDE)
                    .setReference(soapResp.getReference())
                    .setCentreSource(soapResp.getCentreSource())
                    .setEtaMinutes(soapResp.getDelaiMinutes())
                    .build());
            responseObserver.onCompleted();

        } catch (Exception e) {
            log.error("Unexpected error in verifierEtReserver", e);
            responseObserver.onError(Status.INTERNAL.withDescription(e.getMessage()).asRuntimeException());
        }
    }

    /** Called inside a short transaction; returns null when local stock cannot satisfy the request. */
    private Reservation tryReserveLocally(VerifierEtReserverRequest request, String lieuId) {
        Optional<StockNiveau> stockOpt = stockRepo.findByKeyForUpdate(
                lieuId,
                request.getGroupeSanguin().name(),
                request.getComposant().name());

        if (stockOpt.isEmpty() || stockOpt.get().getDisponible() < request.getQuantite()) {
            return null;
        }
        StockNiveau stock = stockOpt.get();
        stock.setDisponible(stock.getDisponible() - request.getQuantite());
        stock.setReserve(stock.getReserve() + request.getQuantite());
        stockRepo.save(stock);

        Reservation r = buildReservation(request, lieuId);
        r.setStatut(StatutReservation.RESERVEE_STOCK_LOCAL.name());
        reservationRepo.save(r);

        publishStockChange(List.of(stock));
        return r;
    }

    // =================================================================
    // S4-09 — ConsulterReservation
    // =================================================================

    @Override
    public void consulterReservation(ConsulterReservationRequest request,
                                     StreamObserver<ConsulterReservationResponse> responseObserver) {
        try {
            Reservation r = reservationRepo.findByDemandeId(request.getDemandeId()).orElse(null);
            if (r == null) {
                responseObserver.onError(Status.NOT_FOUND
                        .withDescription("reservation not found for demande " + request.getDemandeId())
                        .asRuntimeException());
                return;
            }
            responseObserver.onNext(ConsulterReservationResponse.newBuilder()
                    .setDemandeId(r.getDemandeId())
                    .setStatut(ReservationStatuts.toProto(r.getStatut()))
                    .setReference(r.getReference() != null ? r.getReference() : "")
                    .setCentreSource(r.getCentreSource() != null ? r.getCentreSource() : "")
                    .setEtaMinutes(r.getEtaMinutes() != null ? r.getEtaMinutes() : 0)
                    .build());
            responseObserver.onCompleted();
        } catch (Exception e) {
            responseObserver.onError(Status.INTERNAL.withDescription(e.getMessage()).asRuntimeException());
        }
    }

    // =================================================================
    // S4-07 — EnregistrerPrelevement
    // =================================================================

    @Override
    public void enregistrerPrelevement(EnregistrerPrelevementRequest request,
                                       StreamObserver<EnregistrerPrelevementResponse> responseObserver) {
        try {
            if (request.getVolumeMl() != volumePrelevementMl) {
                responseObserver.onError(Status.INVALID_ARGUMENT
                        .withDescription("volume_ml must be " + volumePrelevementMl)
                        .asRuntimeException());
                return;
            }
            if (request.getGroupeSanguin() == GroupeSanguin.GROUPE_SANGUIN_UNSPECIFIED
                    || request.getGroupeSanguin() == GroupeSanguin.UNRECOGNIZED) {
                responseObserver.onError(Status.INVALID_ARGUMENT
                        .withDescription("groupe_sanguin must be a known value").asRuntimeException());
                return;
            }

            // Idempotency
            Optional<Prelevement> existing = prelevementRepo.findByDonId(request.getDonId());
            if (existing.isPresent()) {
                answerStoredPrelevement(existing.get(), request.getDatePrelevement(), responseObserver);
                return;
            }

            // Insert as A_DECLARER in a short transaction, then call CNTS outside it.
            // Two concurrent first calls can both miss findByDonId() above and then race
            // on the unique don_id: the loser must answer with the winner's row instead
            // of INTERNAL, so a repeated don_id stays idempotent (R18).
            Prelevement p;
            try {
                p = inTransaction(() -> {
                    Prelevement fresh = new Prelevement();
                    fresh.setDonId(request.getDonId());
                    fresh.setDonneurId(request.getDonneurId());
                    fresh.setCentreId(request.getCentreId());
                    fresh.setGroupeSanguin(request.getGroupeSanguin().name());
                    fresh.setVolumeMl(request.getVolumeMl());
                    fresh.setStatut("A_DECLARER");
                    return prelevementRepo.save(fresh);
                });
            } catch (DataIntegrityViolationException duplicateInsert) {
                Prelevement winner = prelevementRepo.findByDonId(request.getDonId())
                        .orElseThrow(() -> duplicateInsert);
                log.info("Concurrent first call already inserted don {}; answering with the stored row",
                        request.getDonId());
                answerStoredPrelevement(winner, request.getDatePrelevement(), responseObserver);
                return;
            }

            declareToCnts(p, request.getDatePrelevement(), responseObserver);

        } catch (Exception e) {
            log.error("Unexpected error in enregistrerPrelevement", e);
            responseObserver.onError(Status.INTERNAL.withDescription(e.getMessage()).asRuntimeException());
        }
    }

    /** Answers a don that is already stored, resuming the declaration when it is still pending. */
    private void answerStoredPrelevement(Prelevement p, String datePrelevement,
                                         StreamObserver<tn.iit.blood.donstock.v1.EnregistrerPrelevementResponse> responseObserver) {
        if ("A_DECLARER".equals(p.getStatut())) {
            declareToCnts(p, datePrelevement, responseObserver);
            return;
        }
        responseObserver.onNext(EnregistrerPrelevementResponse.newBuilder()
                .setNumeroDonNational(p.getNumeroDonNational() != null ? p.getNumeroDonNational() : "")
                .setStatut(p.getStatut())
                .build());
        responseObserver.onCompleted();
    }

    private void declareToCnts(Prelevement p, String datePrelevement,
                               StreamObserver<tn.iit.blood.donstock.v1.EnregistrerPrelevementResponse> responseObserver) {
        LocalDate date;
        try {
            date = parseIsoDate(datePrelevement, "date_prelevement");
        } catch (IllegalArgumentException e) {
            responseObserver.onError(Status.INVALID_ARGUMENT
                    .withDescription(e.getMessage()).asRuntimeException());
            return;
        }

        // A mobile collection feeds the CRTS of its region, both at CNTS and in stock_niveau.
        // Without a regional CRTS there is no stock destination, so the donation must stay
        // A_DECLARER instead of being declared against the (stockless) mobile site.
        String stockCentreId;
        try {
            stockCentreId = centreResolver.resolveStockCentreId(p.getCentreId());
        } catch (StockDestinationUnavailableException e) {
            log.warn("Cannot declare don {}, keeping it A_DECLARER: {}", p.getDonId(), e.getMessage());
            responseObserver.onError(Status.UNAVAILABLE
                    .withDescription("No stock destination configured for the collecting centre; "
                            + "donation kept pending")
                    .asRuntimeException());
            return;
        }

        tn.iit.blood.donstock.soap.client.EnregistrerPrelevementResponse soapResp;
        try {
            soapResp = cntsClient.enregistrerPrelevement(
                    p.getDonId(),
                    p.getGroupeSanguin(),
                    p.getVolumeMl(),
                    stockCentreId,
                    date);
        } catch (PrelevementInvalideException e) {
            log.warn("PrelevementInvalide for don {}: {}", p.getDonId(), e.getMessage());
            responseObserver.onError(Status.INVALID_ARGUMENT
                    .withDescription(e.getMessage()).asRuntimeException());
            return;
        } catch (Exception e) {
            // CNTS down — stays A_DECLARER, Donneurs' retry job will call again.
            log.warn("CNTS unavailable for don {}, staying A_DECLARER: {}", p.getDonId(), e.getMessage());
            responseObserver.onError(Status.UNAVAILABLE
                    .withDescription("CNTS service unavailable; will retry later")
                    .asRuntimeException());
            return;
        }

        // Two callers may have observed A_DECLARER before either SOAP call returned
        // and both then receive the same idempotent CNTS answer. Only the caller
        // that wins this atomic A_DECLARER → QUALIFICATION_EN_COURS transition may
        // increment en_qualification, otherwise phantom pouches are created.
        inTransaction(() -> {
            int claimed = prelevementRepo.compareAndSetStatut(
                    p.getDonId(), "A_DECLARER", "QUALIFICATION_EN_COURS",
                    soapResp.getNumeroDonNational());
            if (claimed == 0) {
                log.info("Prelevement {} was already declared by a concurrent call; "
                        + "skipping qualification stock increment", p.getDonId());
                return null;
            }
            p.setNumeroDonNational(soapResp.getNumeroDonNational());
            p.setStatut("QUALIFICATION_EN_COURS");

            List<StockNiveau> changed = new ArrayList<>();
            for (String composant : ALL_COMPOSANTS) {
                stockRepo.findByKeyForUpdate(stockCentreId, p.getGroupeSanguin(), composant)
                        .ifPresent(stock -> {
                            stock.setEnQualification(stock.getEnQualification() + 1);
                            stockRepo.save(stock);
                            changed.add(stock);
                        });
            }
            if (!changed.isEmpty()) {
                publishStockChange(changed);
            }
            return null;
        });

        log.info("Prelevement declared to CNTS: don={} → numeroDonNational={} (stock centre={})",
                p.getDonId(), soapResp.getNumeroDonNational(), stockCentreId);
        responseObserver.onNext(EnregistrerPrelevementResponse.newBuilder()
                .setNumeroDonNational(soapResp.getNumeroDonNational())
                .setStatut("QUALIFICATION_EN_COURS")
                .build());
        responseObserver.onCompleted();
    }

    // =================================================================
    // S4-09 — DelivrerCertificat
    // =================================================================

    @Override
    public void delivrerCertificat(DelivrerCertificatRequest request,
                                   StreamObserver<DelivrerCertificatResponse> responseObserver) {
        try {
            Prelevement p = prelevementRepo.findByDonId(request.getDonId()).orElse(null);
            if (p == null) {
                responseObserver.onError(Status.NOT_FOUND
                        .withDescription("prelevement not found for don " + request.getDonId())
                        .asRuntimeException());
                return;
            }
            if (p.getNumeroDonNational() == null || p.getNumeroDonNational().isBlank()) {
                responseObserver.onError(Status.FAILED_PRECONDITION
                        .withDescription("No numero_don_national yet for don " + request.getDonId())
                        .asRuntimeException());
                return;
            }

            // Idempotency (R25) — same don always gets same certificate
            if (p.getNumeroCertificat() != null) {
                responseObserver.onNext(DelivrerCertificatResponse.newBuilder()
                        .setNumeroCertificat(p.getNumeroCertificat())
                        .setDateEmission(p.getDateCertificat() != null ? p.getDateCertificat().toString() : "")
                        .setStatut("VALIDE")
                        .build());
                responseObserver.onCompleted();
                return;
            }

            LocalDate dateDon;
            try {
                dateDon = parseIsoDate(request.getDateDon(), "date_don");
            } catch (IllegalArgumentException e) {
                responseObserver.onError(Status.INVALID_ARGUMENT
                        .withDescription(e.getMessage()).asRuntimeException());
                return;
            }

            String stockCentreId;
            try {
                stockCentreId = centreResolver.resolveStockCentreId(p.getCentreId());
            } catch (StockDestinationUnavailableException e) {
                // A certificate does not move stock; keep it issuable for a donation that
                // was declared before the stock destination was known by reporting the
                // collecting centre to CNTS (the previous fallback).
                log.warn("No stock destination for certificate of don {}; using collecting centre {}: {}",
                        p.getDonId(), p.getCentreId(), e.getMessage());
                stockCentreId = p.getCentreId();
            }

            tn.iit.blood.donstock.soap.client.DelivrerCertificatDonResponse soapResp;
            try {
                soapResp = cntsClient.delivrerCertificatDon(
                        p.getDonId(),
                        p.getNumeroDonNational(),
                        request.getDonneurRef(),
                        stockCentreId,
                        dateDon);
            } catch (CertificatRefuseException e) {
                log.warn("CertificatRefuse for don {}: {}", p.getDonId(), e.getMessage());
                responseObserver.onError(Status.FAILED_PRECONDITION
                        .withDescription(e.getMessage()).asRuntimeException());
                return;
            } catch (Exception e) {
                log.warn("CNTS unavailable for certificate of don {}: {}", p.getDonId(), e.getMessage());
                responseObserver.onError(Status.UNAVAILABLE
                        .withDescription("CNTS service unavailable; certificate will be retried")
                        .asRuntimeException());
                return;
            }

            LocalDate dateEmission = toLocalDate(soapResp.getDateEmission());
            inTransaction(() -> {
                p.setNumeroCertificat(soapResp.getNumeroCertificat());
                p.setDateCertificat(dateEmission);
                prelevementRepo.save(p);
                return null;
            });

            log.info("Certificate issued for don {}: {}", p.getDonId(), soapResp.getNumeroCertificat());
            responseObserver.onNext(DelivrerCertificatResponse.newBuilder()
                    .setNumeroCertificat(soapResp.getNumeroCertificat())
                    .setDateEmission(dateEmission != null ? dateEmission.toString() : "")
                    .setStatut("VALIDE")
                    .build());
            responseObserver.onCompleted();

        } catch (Exception e) {
            responseObserver.onError(Status.INTERNAL.withDescription(e.getMessage()).asRuntimeException());
        }
    }

    // =================================================================
    // S4-10 — SuivreNiveauxStock (server streaming)
    // =================================================================

    @Override
    public void suivreNiveauxStock(SuivreNiveauxStockRequest request,
                                   StreamObserver<NiveauStockMessage> responseObserver) {
        if (request.getGroupeSanguin() == GroupeSanguin.UNRECOGNIZED) {
            responseObserver.onError(Status.INVALID_ARGUMENT
                    .withDescription("groupe_sanguin must be a known value").asRuntimeException());
            return;
        }

        String subscriberId = streamRegistry.register(request, responseObserver);

        String lieuFilter  = request.getLieuId().isBlank() ? null : request.getLieuId();
        String groupFilter = request.getGroupeSanguin().getNumber() == 0 ? null
                           : request.getGroupeSanguin().name();

        List<StockNiveau> snapshot = stockRepo.findByFilters(lieuFilter, groupFilter);
        for (StockNiveau s : snapshot) {
            Lieu lieu = lieuRepo.findById(s.getLieuId()).orElse(null);
            try {
                responseObserver.onNext(StockNiveauMapper.toProto(s, lieu));
            } catch (Exception e) {
                log.warn("Failed to send snapshot message: {}", e.getMessage());
                streamRegistry.unregister(subscriberId);
                return;
            }
        }
        log.info("Sent initial snapshot of {} rows to new subscriber", snapshot.size());
    }

    // =================================================================
    // A1 — MettreAJourSeuils (admin alert thresholds)
    // =================================================================

    @Override
    public void mettreAJourSeuils(MettreAJourSeuilsRequest request,
                                  StreamObserver<MettreAJourSeuilsResponse> responseObserver) {
        String lieuId = request.getLieuId();
        if (lieuId == null || lieuId.isBlank()) {
            responseObserver.onError(Status.INVALID_ARGUMENT
                    .withDescription("lieu_id is required").asRuntimeException());
            return;
        }
        if (request.getSeuilsCount() == 0) {
            responseObserver.onError(Status.INVALID_ARGUMENT
                    .withDescription("at least one threshold is required").asRuntimeException());
            return;
        }
        if (lieuRepo.findById(lieuId).isEmpty()) {
            responseObserver.onError(Status.NOT_FOUND
                    .withDescription("unknown lieu_id: " + lieuId).asRuntimeException());
            return;
        }

        // Reject the whole request before touching a row, so a malformed pair
        // never half-applies (R18 stays a single effect per call).
        Set<String> seen = new HashSet<>();
        for (SeuilAlerte seuil : request.getSeuilsList()) {
            String groupe = seuil.getGroupeSanguin().name();
            String composant = seuil.getComposant().name();
            if (seuil.getGroupeSanguin() == GroupeSanguin.GROUPE_SANGUIN_UNSPECIFIED
                    || seuil.getGroupeSanguin() == GroupeSanguin.UNRECOGNIZED
                    || seuil.getComposant() == Composant.COMPOSANT_UNSPECIFIED
                    || seuil.getComposant() == Composant.UNRECOGNIZED) {
                responseObserver.onError(Status.INVALID_ARGUMENT
                        .withDescription("groupe_sanguin and composant must be known values")
                        .asRuntimeException());
                return;
            }
            if (seuil.getSeuilAlerte() < 0) {
                responseObserver.onError(Status.INVALID_ARGUMENT
                        .withDescription("seuil_alerte must be >= 0").asRuntimeException());
                return;
            }
            String key = groupe + "|" + composant;
            if (!seen.add(key)) {
                responseObserver.onError(Status.INVALID_ARGUMENT
                        .withDescription("duplicate threshold for " + key)
                        .asRuntimeException());
                return;
            }
        }

        try {
            List<StockNiveau> updated = inTransaction(() -> {
                List<StockNiveau> rows = new ArrayList<>();
                for (SeuilAlerte seuil : request.getSeuilsList()) {
                    Optional<StockNiveau> existing = stockRepo.findByKeyForUpdate(
                            lieuId,
                            seuil.getGroupeSanguin().name(),
                            seuil.getComposant().name());
                    if (existing.isEmpty()) {
                        continue;
                    }
                    StockNiveau row = existing.get();
                    row.setSeuilAlerte(seuil.getSeuilAlerte());
                    rows.add(stockRepo.save(row));
                }
                return rows;
            });

            if (!updated.isEmpty()) {
                publishStockChange(updated);
            }

            Lieu lieu = lieuRepo.findById(lieuId).orElse(null);
            MettreAJourSeuilsResponse.Builder builder =
                    MettreAJourSeuilsResponse.newBuilder().setLieuId(lieuId);
            for (StockNiveau row : stockRepo.findByLieuId(lieuId)) {
                builder.addNiveaux(StockNiveauMapper.toProto(row, lieu));
            }
            responseObserver.onNext(builder.build());
            responseObserver.onCompleted();
        } catch (Exception e) {
            log.error("Failed to update thresholds for lieu {}: {}", lieuId, e.getMessage(), e);
            responseObserver.onError(Status.INTERNAL
                    .withDescription(e.getMessage()).asRuntimeException());
        }
    }

    // =================================================================
    // Helpers
    // =================================================================

    private void publishStockChange(List<StockNiveau> rows) {
        eventPublisher.publishEvent(new StockChangeEvent(this, rows));
    }

    private Reservation buildReservation(VerifierEtReserverRequest request, String lieuId) {
        Reservation r = new Reservation();
        r.setDemandeId(request.getDemandeId());
        r.setLieuId(lieuId);
        r.setGroupeSanguin(request.getGroupeSanguin().name());
        r.setComposant(request.getComposant().name());
        r.setQuantite(request.getQuantite());
        return r;
    }

    private VerifierEtReserverResponse toVerifierResponse(Reservation r) {
        return VerifierEtReserverResponse.newBuilder()
                .setStatut(ReservationStatuts.toProto(r.getStatut()))
                .setReference(r.getReference() != null ? r.getReference() : "")
                .setCentreSource(r.getCentreSource() != null ? r.getCentreSource() : "")
                .setEtaMinutes(r.getEtaMinutes() != null ? r.getEtaMinutes() : 0)
                .build();
    }

    /**
     * Two concurrent first calls can both miss findByDemandeId() and then race on the
     * unique demande_id. The loser answers with the reservation the winner stored,
     * instead of surfacing INTERNAL, so a repeated demande_id stays idempotent (R18).
     */
    private void answerStoredReservation(String demandeId, RuntimeException duplicateInsert,
                                         StreamObserver<VerifierEtReserverResponse> responseObserver) {
        Optional<Reservation> stored = reservationRepo.findByDemandeId(demandeId);
        if (stored.isEmpty()) {
            throw duplicateInsert;
        }
        log.info("Concurrent first call already inserted demande {}; answering with the stored row", demandeId);
        responseObserver.onNext(toVerifierResponse(stored.get()));
        responseObserver.onCompleted();
    }

    /** ISO-8601 date (yyyy-MM-dd), offset date-time or UTC instant → local date. */
    private LocalDate parseIsoDate(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " is required");
        }
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException ignored) {
            try {
                return OffsetDateTime.parse(value).toLocalDate();
            } catch (DateTimeParseException ignoredAgain) {
                try {
                    return Instant.parse(value).atZone(ZoneOffset.UTC).toLocalDate();
                } catch (DateTimeParseException e) {
                    throw new IllegalArgumentException(fieldName + " must be an ISO-8601 date");
                }
            }
        }
    }

    private LocalDate toLocalDate(javax.xml.datatype.XMLGregorianCalendar cal) {
        if (cal == null) return null;
        return LocalDate.of(cal.getYear(), cal.getMonth(), cal.getDay());
    }
}

package tn.iit.blood.service_don_stock.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import tn.iit.blood.service_don_stock.model.Reservation;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ReservationRepository extends JpaRepository<Reservation, Long> {

    Optional<Reservation> findByDemandeId(String demandeId);

    List<Reservation> findByStatut(String statut);

    List<Reservation> findByStatutIn(Collection<String> statuts);

    List<Reservation> findByStatutAndCreatedAtBefore(String statut, Instant before);

    /**
     * Atomic compare-and-set used to serialize the confirmation of one demande.
     *
     * The initial caller stores the reservation as EN_ATTENTE_CONFIRMATION before
     * its first SOAP call, so RetryConfirmerJob can resend the same demandeId while
     * that call is still running. Both answers are idempotent at the CNTS (R18),
     * but only the caller whose UPDATE actually flips the status may increase
     * en_transit, otherwise two success paths create phantom stock.
     *
     * Pass CONFIRMABLE_VALUES as expected statuses: an accepted answer must also
     * be able to replace a shortage mark left by the overlapping call, still once.
     *
     * @return 1 when this caller won the transition, 0 when another caller already did
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE Reservation r " +
           "SET r.statut = :newStatut, " +
           "    r.reference = :reference, " +
           "    r.centreSource = :centreSource, " +
           "    r.etaMinutes = :etaMinutes, " +
           "    r.updatedAt = CURRENT_TIMESTAMP " +
           "WHERE r.demandeId = :demandeId AND r.statut IN :expectedStatuts")
    int compareAndSetStatut(@Param("demandeId") String demandeId,
                            @Param("expectedStatuts") Collection<String> expectedStatuts,
                            @Param("newStatut") String newStatut,
                            @Param("reference") String reference,
                            @Param("centreSource") String centreSource,
                            @Param("etaMinutes") Integer etaMinutes);

    /**
     * Status-only compare-and-set, used for pending → STOCK_INSUFFISANT_PARTOUT.
     *
     * A shortage answer may not overwrite a confirmation recorded by an
     * overlapping call for the same demandeId, so the transition only applies
     * while the row is still pending (R18).
     *
     * @return 1 when this caller won the transition, 0 when the row left pending
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE Reservation r " +
           "SET r.statut = :newStatut, " +
           "    r.updatedAt = CURRENT_TIMESTAMP " +
           "WHERE r.demandeId = :demandeId AND r.statut IN :expectedStatuts")
    int compareAndSetStatut(@Param("demandeId") String demandeId,
                            @Param("expectedStatuts") Collection<String> expectedStatuts,
                            @Param("newStatut") String newStatut);

    /**
     * Deletes a pending reservation whose central order was rejected as invalid
     * (R10). Only pending rows are removed: a concurrent confirmation recorded
     * for the same demandeId is never lost.
     *
     * @return 1 when a pending row was deleted, 0 otherwise
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM Reservation r " +
           "WHERE r.demandeId = :demandeId AND r.statut IN :expectedStatuts")
    int deletePending(@Param("demandeId") String demandeId,
                      @Param("expectedStatuts") Collection<String> expectedStatuts);
}

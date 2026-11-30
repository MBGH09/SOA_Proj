package tn.iit.blood.service_don_stock.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import tn.iit.blood.service_don_stock.model.Prelevement;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface PrelevementRepository extends JpaRepository<Prelevement, Long> {

    Optional<Prelevement> findByDonId(String donId);

    List<Prelevement> findByStatut(String statut);

    List<Prelevement> findByStatutAndCreatedAtBefore(String statut, Instant before);

    /**
     * Atomic compare-and-set used to serialize concurrent declarations of the same
     * don. Only the caller whose UPDATE actually flips the status may increment
     * qualification stock, so a duplicated idempotent CNTS answer cannot create
     * phantom pouches.
     *
     * @return 1 when this caller won the transition, 0 when another caller already did
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE Prelevement p " +
           "SET p.statut = :newStatut, " +
           "    p.numeroDonNational = :numeroDonNational, " +
           "    p.updatedAt = CURRENT_TIMESTAMP " +
           "WHERE p.donId = :donId AND p.statut = :expectedStatut")
    int compareAndSetStatut(@Param("donId") String donId,
                            @Param("expectedStatut") String expectedStatut,
                            @Param("newStatut") String newStatut,
                            @Param("numeroDonNational") String numeroDonNational);
}

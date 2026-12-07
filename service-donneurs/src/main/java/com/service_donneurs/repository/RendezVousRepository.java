package com.service_donneurs.repository;

import com.service_donneurs.model.RendezVous;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;

public interface RendezVousRepository
        extends JpaRepository<RendezVous, Long> {

    List<RendezVous> findByDonneurId(Long donneurId);

    long countByCreneauIdAndStatut(
        Long creneauId,
        String statut);
    List<RendezVous> findByDonneurIdAndStatut(
        Long donneurId,
        String statut);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select rendezVous from RendezVous rendezVous where rendezVous.id = :id")
    Optional<RendezVous> findByIdForUpdate(@Param("id") Long id);

}
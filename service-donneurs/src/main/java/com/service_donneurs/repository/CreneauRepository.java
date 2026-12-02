package com.service_donneurs.repository;

import java.util.List;
import java.util.Optional;
import java.time.LocalDateTime;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.service_donneurs.model.Creneau;
import jakarta.persistence.LockModeType;

public interface CreneauRepository
        extends JpaRepository<Creneau, Long> {

    List<Creneau> findByCentreId(Long centreId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select creneau from Creneau creneau where creneau.id = :id")
    Optional<Creneau> findByIdForUpdate(@Param("id") Long id);

    List<Creneau> findByCentreIdAndDebutGreaterThanEqualAndDebutLessThanAndFinAfterOrderByDebutAsc(
            Long centreId,
            LocalDateTime debutInclus,
            LocalDateTime debutExclus,
            LocalDateTime finApres);
}
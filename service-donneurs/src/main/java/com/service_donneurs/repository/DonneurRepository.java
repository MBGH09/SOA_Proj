package com.service_donneurs.repository;

import com.service_donneurs.model.Donneur;

import java.util.Optional;

import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

public interface DonneurRepository
        extends JpaRepository<Donneur, Long> {
    Optional<Donneur> findByCin(String cin);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select donneur from Donneur donneur where donneur.id = :id")
    Optional<Donneur> findByIdForUpdate(@Param("id") Long id);

}
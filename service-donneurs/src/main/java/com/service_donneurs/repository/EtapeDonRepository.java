package com.service_donneurs.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.service_donneurs.model.EtapeDon;

public interface EtapeDonRepository
        extends JpaRepository<EtapeDon, Long> {
}

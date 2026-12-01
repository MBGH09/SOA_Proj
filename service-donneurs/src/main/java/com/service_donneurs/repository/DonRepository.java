package com.service_donneurs.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.service_donneurs.model.Don;

public interface DonRepository extends JpaRepository<Don, Long> {

    boolean existsByRendezVous_Id(Long rendezVousId);
} 


package com.service_donneurs.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.service_donneurs.model.Don;
import java.util.Optional;

public interface DonRepository extends JpaRepository<Don, Long> {

    boolean existsByRendezVous_Id(Long rendezVousId);

    Optional<Don> findByNumeroCertificat(String numeroCertificat);
} 


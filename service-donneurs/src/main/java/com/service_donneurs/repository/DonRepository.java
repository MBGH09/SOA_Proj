package com.service_donneurs.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.service_donneurs.model.Don;
import com.service_donneurs.model.CertificatStatut;
import com.service_donneurs.model.EtapeDonType;
import com.service_donneurs.model.StatutSynchro;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface DonRepository extends JpaRepository<Don, Long> {

    boolean existsByRendezVous_Id(Long rendezVousId);

    List<Don> findByDonneur_Id(Long donneurId);

    Optional<Don> findByNumeroCertificat(String numeroCertificat);

    @Query("select don.id from Don don where don.statutSynchro = :statutSynchro and don.etape in :etapes")
    List<Long> findIdsForSynchronizationRetry(
            @Param("statutSynchro") StatutSynchro statutSynchro,
            @Param("etapes") Collection<EtapeDonType> etapes);

    @Query("select don.id from Don don where don.etape = :etape and don.statutSynchro = :statutSynchro and don.certificatStatut = :certificatStatut")
    List<Long> findIdsForCertificateRetry(
            @Param("etape") EtapeDonType etape,
            @Param("statutSynchro") StatutSynchro statutSynchro,
            @Param("certificatStatut") CertificatStatut certificatStatut);
}


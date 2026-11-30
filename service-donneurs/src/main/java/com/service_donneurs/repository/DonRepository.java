package com.service_donneurs.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.service_donneurs.model.Don;
import com.service_donneurs.model.CertificatStatut;
import com.service_donneurs.model.EtapeDonType;
import com.service_donneurs.model.StatutSynchro;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface DonRepository extends JpaRepository<Don, Long> {

    List<Don> findByStatutSynchroAndEtapeIn(
            StatutSynchro statutSynchro,
            Collection<EtapeDonType> etapes);

    List<Don> findByEtapeAndStatutSynchroAndCertificatStatut(
            EtapeDonType etape,
            StatutSynchro statutSynchro,
            CertificatStatut certificatStatut);

    Optional<Don> findByNumeroCertificatAndCertificatStatut(
            String numeroCertificat,
            CertificatStatut certificatStatut);
}


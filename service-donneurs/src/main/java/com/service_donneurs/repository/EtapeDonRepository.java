package com.service_donneurs.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.service_donneurs.model.EtapeDon;
import com.service_donneurs.model.EtapeDonType;

import java.util.List;
import java.util.Optional;

public interface EtapeDonRepository
        extends JpaRepository<EtapeDon, Long> {

    List<EtapeDon> findByDon_IdOrderByDateHeureAsc(Long donId);

    Optional<EtapeDon> findFirstByDon_IdAndEtapeOrderByDateHeureDesc(
            Long donId,
            EtapeDonType etape);
}

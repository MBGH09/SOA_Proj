package com.service_donneurs.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** The donation visit as exposed by {@code /api/v1/dons} (study §7.2). */
public record DonResponse(

        Long id,

        LocalDateTime dateDebut,

        DonneurResponse donneur,

        CentreResponse centre,

        RendezVousResponse rendezVous,

        String etape,

        String decision,

        String statutSynchro,

        String numeroDonNational,

        String certificatStatut,

        String numeroCertificat,

        LocalDate dateCertificat

) {
}

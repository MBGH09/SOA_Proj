package com.service_donneurs.dto;

import java.time.LocalDate;

public record CertificatDonResponse(
        Long donId,
        String statut,
        String numeroCertificat,
        String numeroDonNational,
        LocalDate dateDon,
        LocalDate dateEmission,
        String nomDonneur,
        String cinMasque,
        String centre,
        int volumeMl,
        String autoriteEmettrice) {

    /** Historical shape kept for existing callers. */
    public CertificatDonResponse(
            String statut,
            String numeroCertificat,
            String numeroDonNational,
            LocalDate dateEmission,
            String nomDonneur,
            String cinMasque,
            String centre,
            int volumeMl,
            String autoriteEmettrice) {
        this(
                null,
                statut,
                numeroCertificat,
                numeroDonNational,
                null,
                dateEmission,
                nomDonneur,
                cinMasque,
                centre,
                volumeMl,
                autoriteEmettrice);
    }
}

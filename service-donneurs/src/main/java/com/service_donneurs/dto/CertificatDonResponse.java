package com.service_donneurs.dto;

import java.time.LocalDate;

public record CertificatDonResponse(
        String statut,
        String numeroCertificat,
        String numeroDonNational,
        LocalDate dateEmission,
        String nomDonneur,
        String cinMasque,
        String centre,
        int volumeMl,
        String autoriteEmettrice) {
}

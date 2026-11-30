package com.service_donneurs.dto;

import java.time.LocalDate;

public record CertificatResponse(
        Long donId,
        String numeroCertificat,
        String numeroDonNational,
        String donneurNom,
        String cinMasque,
        LocalDate dateDon,
        Long centreId,
        String centre,
        Integer volumeMl,
        String autorite,
        String statut) {
}

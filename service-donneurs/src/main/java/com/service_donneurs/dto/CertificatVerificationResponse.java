package com.service_donneurs.dto;

import java.time.LocalDate;

public record CertificatVerificationResponse(
        boolean valide,
        LocalDate date,
        String centre) {
}

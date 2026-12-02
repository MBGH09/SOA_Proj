package com.service_donneurs.dto;

import java.time.LocalDate;

public record CertificatVerificationResponse(
        boolean valid,
        LocalDate date,
        String centre) {
}

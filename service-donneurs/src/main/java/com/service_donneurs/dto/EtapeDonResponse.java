package com.service_donneurs.dto;

import java.time.LocalDateTime;

import com.service_donneurs.model.EtapeDonType;

public record EtapeDonResponse(
        Long id,
        EtapeDonType etape,
        LocalDateTime dateHeure,
        String donnees) {
}

package com.service_donneurs.dto;

import java.time.LocalDateTime;

public record RendezVousResponse(

        Long id,

        Long donneurId,

        Long centreId,

        Long creneauId,

        String canal,

        String statut,

        String donneurNom,

        String centreNom,

        LocalDateTime debut,

        LocalDateTime fin

) {
}

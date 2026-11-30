package com.service_donneurs.dto;

public record DonResponse(

        Long id,

        Long donneurId,

        Long centreId,

        String etape,

        String decision

) {
}
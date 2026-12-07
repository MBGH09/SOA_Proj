package com.service_donneurs.dto;
public record DonStartRequest(

        Long donneurId,

        Long centreId,

        Long rendezVousId,

        String cin,

        String questionnaire

) {
}
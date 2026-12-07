package com.service_donneurs.dto;

/**
 * Completes the reception of a visit already opened at {@code ACCUEIL}
 * (R6): the CIN is checked against the donor and the questionnaire recorded.
 */
public record ReceptionRequest(

        String cin,

        String questionnaire

) {
}

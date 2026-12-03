package com.service_donneurs.dto;

/**
 * One eligibility rule of study §7.1 (R1-R4), evaluated in order.
 *
 * @param regle     the rule identifier (R1_AGE, R2_PREMIER_DON_APRES_65,
 *                  R3_POIDS, R4_AJOURNEMENT)
 * @param satisfait whether the donor satisfies the rule
 * @param valeur    the observed value (age, weight, deferral code), may be null
 * @param seuil     the configured threshold that applies, may be null
 */
public record EligibilityControl(
        String regle,
        boolean satisfait,
        String valeur,
        String seuil) {
}

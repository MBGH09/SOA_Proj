package com.service_donneurs.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * Eligibility result of one donor (study §7.1).
 *
 * <p>{@code eligible} stays the historical shortcut ({@code statut == ELIGIBLE});
 * {@code statut} and {@code controles} carry the detail the screens display.
 * An active deferral (R4) yields {@code AJOURNE_TEMPORAIREMENT} with the end
 * date; every other failed rule yields {@code NON_ELIGIBLE}.</p>
 */
public record EligibilityResponse(
        boolean eligible,
        String statut,
        String motif,
        LocalDate dateFinAjournement,
        List<EligibilityControl> controles) {

    /** Historical two-argument shape kept for existing callers. */
    public EligibilityResponse(boolean eligible, String motif) {
        this(
                eligible,
                eligible ? "ELIGIBLE" : "NON_ELIGIBLE",
                motif,
                null,
                List.of());
    }
}

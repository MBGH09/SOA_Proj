package com.service_demandes.dto;

import com.service_demandes.entity.Composant;
import com.service_demandes.entity.GroupeSanguin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * One alert threshold of a {@code PUT /stock/lieux/{lieuId}/seuils} request.
 * The contract defines the group and component as the {@link GroupeSanguin}
 * and {@link Composant} enums, so an unknown value is rejected as a 400 while
 * the JSON is read (R10).
 */
public record SeuilAlerteRequest(
        @NotNull GroupeSanguin groupeSanguin,
        @NotNull Composant composant,
        @NotNull @Min(0) @Max(10000) Integer seuilAlerte) {
}

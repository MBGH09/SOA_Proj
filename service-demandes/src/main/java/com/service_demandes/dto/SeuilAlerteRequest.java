package com.service_demandes.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * One alert threshold of a {@code PUT /stock/lieux/{lieuId}/seuils} request.
 * The group and component are entity names ({@code A_POS}, {@code CGR}, ...).
 */
public record SeuilAlerteRequest(
        @NotBlank String groupeSanguin,
        @NotBlank String composant,
        @NotNull @Min(0) @Max(10000) Integer seuilAlerte) {
}

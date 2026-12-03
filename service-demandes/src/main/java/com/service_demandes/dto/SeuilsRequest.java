package com.service_demandes.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/** Body of {@code PUT /stock/lieux/{lieuId}/seuils} (admin settings, A1). */
public record SeuilsRequest(
        @NotEmpty @Valid List<SeuilAlerteRequest> seuils) {
}

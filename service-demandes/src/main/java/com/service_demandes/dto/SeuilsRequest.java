package com.service_demandes.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

/** Body of {@code PUT /stock/lieux/{lieuId}/seuils} (admin settings, A1). */
public record SeuilsRequest(
        @NotEmpty List<@Valid SeuilAlerteRequest> seuils) {
}

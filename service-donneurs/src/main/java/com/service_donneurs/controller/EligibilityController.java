package com.service_donneurs.controller;

import com.service_donneurs.dto.EligibilityResponse;
import com.service_donneurs.service.DonneurService;
import com.service_donneurs.service.EligibilityService;
import org.springframework.web.bind.annotation.*;

@RestController
public class EligibilityController {

    private final EligibilityService eligibilityService;
    private final DonneurService donneurService;

    public EligibilityController(
            EligibilityService eligibilityService,
            DonneurService donneurService) {
        this.eligibilityService = eligibilityService;
        this.donneurService = donneurService;
    }

    /**
     * Canonical eligibility route: a donor reads only their own record; staff
     * and admins may read any donor (R1-R4).
     */
    @GetMapping("/api/v1/donneurs/{id}/eligibilite")
    public EligibilityResponse verifierDonneur(
            @PathVariable Long id,
            @RequestHeader(name = "X-User-Id", required = false) String userId,
            @RequestHeader(name = "X-User-Role", required = false) String userRole) {

        donneurService.getById(id, userId, userRole);
        return eligibilityService.verifierParDonneurId(id);
    }

    /**
     * Historical alias kept for existing clients.
     *
     * @deprecated use {@code GET /api/v1/donneurs/{id}/eligibilite}
     */
    @Deprecated
    @GetMapping("/api/eligibility/{cin}")
    public EligibilityResponse verifier(
            @PathVariable String cin) {

        return eligibilityService.verifierParCin(cin);
    }
}

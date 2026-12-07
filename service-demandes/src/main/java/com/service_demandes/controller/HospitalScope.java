package com.service_demandes.controller;

import org.springframework.http.HttpStatus;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

/** Resolves the hospital scope forwarded by the authenticated Gateway. */
final class HospitalScope {

    private HospitalScope() {
    }

    /**
     * Returns the hospital id to apply to a request. {@code null} means the
     * administrator has an unrestricted view (or a direct service test has no
     * Gateway identity headers).
     */
    static String forRole(String role, String hospitalId) {
        if (!StringUtils.hasText(role)) {
            return null;
        }
        if ("ADMIN".equals(role)) {
            return null;
        }
        if (!"HOPITAL".equals(role)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Accès réservé aux hôpitaux et administrateurs.");
        }
        if (!StringUtils.hasText(hospitalId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Identifiant hospitalier manquant.");
        }
        return hospitalId;
    }

    static void requireOwnHospital(String role, String hospitalId, String requestedHospitalId) {
        String scope = forRole(role, hospitalId);
        if (scope != null && !scope.equals(requestedHospitalId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Cette demande appartient à un autre hôpital.");
        }
    }
}

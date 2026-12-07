package com.service_donneurs.dto;

import java.time.LocalDate;

public record DonneurRequest(
        String cin,
        String nom,
        String prenom,
        LocalDate dateNaissance,
        Integer poidsKg,
        String groupeSanguin,
        String ville,
        String telephone,
        Boolean premierDon,
        // Chosen at registration; hashed before storage and never read back.
        // Optional on update: null keeps the existing password.
        String motDePasse
) {
}
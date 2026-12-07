package com.service_donneurs.dto;

/**
 * Réponse d'une authentification réussie : l'id du donneur devient le sujet du
 * JWT émis par le Gateway, et le CIN confirme l'identité. Aucun hachage ni mot
 * de passe n'y figure.
 */
public record DonneurAuthentificationResponse(
        Long id,
        String cin
) {
}

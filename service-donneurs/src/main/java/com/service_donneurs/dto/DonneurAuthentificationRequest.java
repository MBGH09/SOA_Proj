package com.service_donneurs.dto;

/**
 * Connexion d'un donneur (usage interne, appelé par le Gateway).
 *
 * <p>Le CIN sert de nom d'utilisateur et le mot de passe est comparé au hachage
 * stocké. Aucun de ces champs n'est renvoyé par l'API.</p>
 */
public record DonneurAuthentificationRequest(
        String cin,
        String motDePasse
) {
}

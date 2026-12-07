package com.service_donneurs.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Hachage des mots de passe des donneurs.
 *
 * <p>Le CIN identifie le donneur, mais le mot de passe est vérifié ici, dans le
 * service qui possède la donnée (une base par service). {@code spring-security-crypto}
 * n'apporte que l'encodeur : aucune chaîne de filtres HTTP n'est installée.</p>
 */
@Configuration
public class PasswordConfiguration {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}

package com.service_demandes;

import com.service_demandes.config.DemandesRulesProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * Point d'entrée. La classe est à la racine du package com.service_demandes
 * pour que les entités, dépôts, services et contrôleurs des sous-packages soient trouvés.
 * Scheduling is enabled via {@link com.service_demandes.config.SchedulingConfig}.
 */
@SpringBootApplication
@EnableConfigurationProperties(DemandesRulesProperties.class)
public class ServiceDemandesApplication {

    public static void main(String[] args) {
        SpringApplication.run(ServiceDemandesApplication.class, args);
    }
}

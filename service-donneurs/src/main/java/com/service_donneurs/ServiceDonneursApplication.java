package com.service_donneurs;

import com.service_donneurs.config.BloodRulesProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableConfigurationProperties(BloodRulesProperties.class)
@EnableScheduling
public class ServiceDonneursApplication {

	public static void main(String[] args) {
		SpringApplication.run(ServiceDonneursApplication.class, args);
	}

}

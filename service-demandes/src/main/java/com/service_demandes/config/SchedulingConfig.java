package com.service_demandes.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Enables {@code @Scheduled} jobs only when task scheduling is on.
 * Tests set {@code spring.task.scheduling.enabled=false} so ReconciliationJob
 * does not race other SpringBootTest classes on a shared JVM.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "spring.task.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class SchedulingConfig {
}

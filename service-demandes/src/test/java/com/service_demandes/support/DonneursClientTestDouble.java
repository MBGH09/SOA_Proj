package com.service_demandes.support;

import com.service_demandes.client.DonneursClient;
import com.service_demandes.config.DemandesRulesProperties;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

/**
 * Test Donneurs client with a real Resilience4j {@code donneurs} circuit breaker.
 * Replaces {@link DonneursClient} in the {@code test} profile unless a test uses {@code @MockitoBean}.
 */
@Component
@Primary
@Profile("test")
public class DonneursClientTestDouble extends DonneursClient {

    private final AtomicReference<Supplier<Boolean>> comportement =
            new AtomicReference<>(() -> {
                throw new DonneursIndisponibleException("comportement non configuré");
            });

    public DonneursClientTestDouble(DemandesRulesProperties props) {
        super(props);
    }

    public void configurerComportement(Supplier<Boolean> comportement) {
        this.comportement.set(comportement);
    }

    public void simulerIndisponible() {
        configurerComportement(() -> {
            throw new DonneursIndisponibleException("timeout", new RuntimeException("simulé"));
        });
    }

    public void simulerValide() {
        configurerComportement(() -> true);
    }

    @Override
    @CircuitBreaker(name = "donneurs", fallbackMethod = "fallbackTest")
    public boolean verifierCertificat(String numeroCertificat) {
        return comportement.get().get();
    }

    @SuppressWarnings("unused")
    private boolean fallbackTest(String numeroCertificat, CallNotPermittedException ex) {
        throw new DonneursIndisponibleException("Disjoncteur ouvert vers service-donneurs", ex);
    }
}

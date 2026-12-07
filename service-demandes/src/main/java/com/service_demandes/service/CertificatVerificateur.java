package com.service_demandes.service;

import com.service_demandes.client.DonneursClient;
import com.service_demandes.client.DonneursClient.CertificatInvalideException;
import com.service_demandes.client.DonneursClient.DonneursIndisponibleException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Vérification d'un certificat auprès de service-donneurs, protégée par le
 * disjoncteur {@code donneurs} (resilience table).
 *
 * <p>Séparé de {@link DonneursClient} pour que la protection reste active
 * lorsque le client HTTP est remplacé par un double de test.</p>
 */
@Component
public class CertificatVerificateur {

    private static final Logger log = LoggerFactory.getLogger(CertificatVerificateur.class);

    private final DonneursClient donneursClient;

    public CertificatVerificateur(DonneursClient donneursClient) {
        this.donneursClient = donneursClient;
    }

    /**
     * @throws CertificatInvalideException  si Donneurs répond 404 (400 côté API)
     * @throws DonneursIndisponibleException si Donneurs est down ou le disjoncteur ouvert
     */
    @CircuitBreaker(
            name = "donneurs",
            fallbackMethod = "quandDonneursIndisponible")
    public boolean verifier(String numeroCertificat) {
        return donneursClient.verifierCertificat(numeroCertificat);
    }

    @SuppressWarnings("unused")
    private boolean quandDonneursIndisponible(
            String numeroCertificat, DonneursIndisponibleException ex) {
        log.warn("service-donneurs injoignable pour le certificat {} : {}",
                numeroCertificat, ex.getMessage());
        throw ex;
    }

    @SuppressWarnings("unused")
    private boolean quandDonneursIndisponible(
            String numeroCertificat, CallNotPermittedException ex) {
        log.warn("Disjoncteur donneurs OUVERT — vérification du certificat {} impossible",
                numeroCertificat);
        throw new DonneursIndisponibleException(
                "Disjoncteur ouvert vers service-donneurs", ex);
    }
}

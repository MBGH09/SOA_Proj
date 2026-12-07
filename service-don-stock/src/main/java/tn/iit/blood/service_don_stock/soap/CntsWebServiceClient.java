package tn.iit.blood.service_don_stock.soap;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.ws.client.core.WebServiceTemplate;
import org.springframework.ws.soap.SoapFault;
import org.springframework.ws.soap.SoapFaultDetailElement;
import org.springframework.ws.soap.client.SoapFaultClientException;
import tn.iit.blood.donstock.soap.client.*;

import javax.xml.datatype.DatatypeFactory;
import javax.xml.datatype.XMLGregorianCalendar;
import java.time.LocalDate;
import java.util.Iterator;

/**
 * S4-12 — SOAP client for service-cnts.
 *
 * Wraps the three operations with Resilience4j retry (3 attempts, exponential
 * backoff from 500 ms) and a circuit breaker, both named "cnts" and configured
 * in application.properties.
 *
 * Fault handling:
 *   PrelevementInvalideFault   → PrelevementInvalideException  (never retried)
 *   StockCentralInsuffisantFault → StockInsuffisantException   (never retried)
 *   CertificatRefuseFault      → CertificatRefuseException     (never retried)
 *
 * Faults are caught before Resilience4j can retry them: they extend
 * RuntimeException but are excluded from both the retry and the circuit breaker
 * via resilience4j.*.instances.cnts.ignore-exceptions in application.properties.
 * A business answer from a healthy CNTS must never open the breaker.
 */
@Component
public class CntsWebServiceClient {

    private static final Logger log = LoggerFactory.getLogger(CntsWebServiceClient.class);

    private final WebServiceTemplate webServiceTemplate;

    @Value("${cnts.url:http://service-cnts:8084/ws}")
    private String cntsUrl;

    public CntsWebServiceClient(WebServiceTemplate cntsWebServiceTemplate) {
        this.webServiceTemplate = cntsWebServiceTemplate;
    }

    // ================================================================
    // Operation 1 — enregistrerPrelevement
    // ================================================================

    @Retry(name = "cnts")
    @CircuitBreaker(name = "cnts")
    public EnregistrerPrelevementResponse enregistrerPrelevement(
            String donIdLocal,
            String groupeSanguin,
            int volumeMl,
            String centreId,
            LocalDate datePrelevement) {

        EnregistrerPrelevementRequest req = new EnregistrerPrelevementRequest();
        req.setDonIdLocal(donIdLocal);
        req.setGroupeSanguin(groupeSanguin);
        req.setVolumeMl(volumeMl);
        req.setCentreId(centreId);
        req.setDatePrelevement(toXmlDate(datePrelevement));

        log.debug("SOAP enregistrerPrelevement → donIdLocal={}", donIdLocal);
        try {
            EnregistrerPrelevementResponse resp = (EnregistrerPrelevementResponse)
                    webServiceTemplate.marshalSendAndReceive(cntsUrl, req);
            log.info("SOAP enregistrerPrelevement ← numeroDonNational={}", resp.getNumeroDonNational());
            return resp;
        } catch (SoapFaultClientException e) {
            handleFault(e);
            throw e; // unreachable — handleFault always throws
        }
    }

    // ================================================================
    // Operation 2 — demanderApprovisionnement
    // ================================================================

    @Retry(name = "cnts")
    @CircuitBreaker(name = "cnts")
    public DemanderApprovisionnementResponse demanderApprovisionnement(
            String hopitalId,
            String region,
            String groupeSanguin,
            String composant,
            int quantite,
            String urgence,
            String demandeId) {

        DemanderApprovisionnementRequest req = new DemanderApprovisionnementRequest();
        req.setHopitalId(hopitalId);
        req.setRegion(region != null ? region : "");
        req.setGroupeSanguin(groupeSanguin);
        req.setComposant(composant);
        req.setQuantite(quantite);
        req.setUrgence(Urgence.fromValue(urgence));
        req.setDemandeId(demandeId);

        log.debug("SOAP demanderApprovisionnement → demandeId={}", demandeId);
        try {
            DemanderApprovisionnementResponse resp = (DemanderApprovisionnementResponse)
                    webServiceTemplate.marshalSendAndReceive(cntsUrl, req);
            log.info("SOAP demanderApprovisionnement ← reference={} centreSource={}",
                    resp.getReference(), resp.getCentreSource());
            return resp;
        } catch (SoapFaultClientException e) {
            handleFault(e);
            throw e;
        }
    }

    // ================================================================
    // Operation 3 — delivrerCertificatDon
    // ================================================================

    @Retry(name = "cnts")
    @CircuitBreaker(name = "cnts")
    public DelivrerCertificatDonResponse delivrerCertificatDon(
            String donIdLocal,
            String numeroDonNational,
            String donneurRef,
            String centreId,
            LocalDate dateDon) {

        DelivrerCertificatDonRequest req = new DelivrerCertificatDonRequest();
        req.setDonIdLocal(donIdLocal);
        req.setNumeroDonNational(numeroDonNational);
        req.setDonneurRef(donneurRef);
        req.setCentreId(centreId);
        req.setDateDon(toXmlDate(dateDon));

        log.debug("SOAP delivrerCertificatDon → donIdLocal={}", donIdLocal);
        try {
            DelivrerCertificatDonResponse resp = (DelivrerCertificatDonResponse)
                    webServiceTemplate.marshalSendAndReceive(cntsUrl, req);
            log.info("SOAP delivrerCertificatDon ← numeroCertificat={}", resp.getNumeroCertificat());
            return resp;
        } catch (SoapFaultClientException e) {
            handleFault(e);
            throw e;
        }
    }

    // ================================================================
    // Helpers
    // ================================================================

    /**
     * Inspects the SOAP fault code and its typed detail element, then throws the
     * matching domain exception. Domain faults must NOT be retried, so they are
     * excluded from the retry via resilience4j.retry.instances.cnts.ignore-exceptions.
     *
     * <p>The CNTS server serialises the business fault name in the
     * {@code <detail>} element and sets the standard {@code Server} fault code,
     * so the detail must be checked before falling back to the code. A
     * {@code Client} fault means the request itself is invalid (R10).</p>
     */
    private void handleFault(SoapFaultClientException e) {
        SoapFault fault = e.getSoapFault();
        String faultCode = fault != null && fault.getFaultCode() != null
                ? fault.getFaultCode().getLocalPart()
                : "";
        String detailName = faultDetailName(fault);
        String faultName = detailName.isBlank() ? faultCode : detailName;
        log.warn("SOAP fault received: code={} detail={} — {}",
                faultCode, detailName, e.getFaultStringOrReason());

        if (faultName.contains("PrelevementInvalide")) {
            throw new PrelevementInvalideException(e.getFaultStringOrReason());
        }
        if (faultName.contains("StockCentralInsuffisant")) {
            throw new StockInsuffisantException(e.getFaultStringOrReason());
        }
        if (faultName.contains("CertificatRefuse")) {
            throw new CertificatRefuseException(e.getFaultStringOrReason());
        }
        if ("Client".equalsIgnoreCase(faultCode) || "Sender".equalsIgnoreCase(faultCode)) {
            throw new DemandeInvalideException(e.getFaultStringOrReason());
        }
        // Unknown fault — rethrow as-is so Resilience4j sees it as a failure
        throw e;
    }

    /** First element name inside {@code <detail>}, or empty when there is none. */
    private static String faultDetailName(SoapFault fault) {
        if (fault == null) {
            return "";
        }
        try {
            var detail = fault.getFaultDetail();
            if (detail == null) {
                return "";
            }
            Iterator<SoapFaultDetailElement> entries = detail.getDetailEntries();
            return entries.hasNext() ? entries.next().getName().getLocalPart() : "";
        } catch (RuntimeException ignored) {
            return "";
        }
    }

    private XMLGregorianCalendar toXmlDate(LocalDate date) {
        try {
            return DatatypeFactory.newInstance()
                    .newXMLGregorianCalendar(date.toString());
        } catch (Exception e) {
            throw new IllegalStateException("Cannot convert date: " + date, e);
        }
    }
}

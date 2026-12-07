package tn.iit.blood.cnts.service;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.iit.blood.cnts.entity.Certificat;
import tn.iit.blood.cnts.entity.PrelevementDeclare;
import tn.iit.blood.cnts.exception.CertificatRefuseException;
import tn.iit.blood.cnts.repository.CertificatRepository;
import tn.iit.blood.cnts.repository.PrelevementDeclareRepository;
import tn.iit.blood.cnts.ws.generated.DelivrerCertificatDonRequest;
import tn.iit.blood.cnts.ws.generated.DelivrerCertificatDonResponse;
import javax.xml.datatype.DatatypeFactory;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.GregorianCalendar;

@Service
@RequiredArgsConstructor
public class CertificatService {

    private final CertificatRepository certificatRepo;
    private final PrelevementDeclareRepository prelevementRepo;

    @Transactional
    public DelivrerCertificatDonResponse delivrer(DelivrerCertificatDonRequest req) {

        // R25 — Idempotency: same donIdLocal → return same certificate
        return certificatRepo.findByDonIdLocal(req.getDonIdLocal())
                .map(this::toResponse)
                .orElseGet(() -> creerNouveau(req));
    }

    private DelivrerCertificatDonResponse creerNouveau(DelivrerCertificatDonRequest req) {

        // Verify the prelevement was declared at CNTS (existence check = R24
        // precondition).
        // R24 (visit TERMINE) is enforced by the caller (service-don-stock, Student 4):
        // it only calls delivrerCertificatDon after the visit reaches TERMINE.
        // CNTS is a national legacy system — it trusts the caller's visit state.
        // Guard here: declaration must exist AND donIdLocal must match.
        PrelevementDeclare p = prelevementRepo
                .findByNumeroDonNational(req.getNumeroDonNational())
                .orElseThrow(() -> new CertificatRefuseException(
                        "Don inconnu : " + req.getNumeroDonNational()));

        // Cross-check: donIdLocal must match the declared prelevement
        if (!p.getDonIdLocal().equals(req.getDonIdLocal())) {
            throw new CertificatRefuseException(
                    "Le donIdLocal ne correspond pas au numéro de don national");
        }

        // Guard R24 — CNTS checks only that the declaration exists and was not explicitly
        // rejected by CNTS itself (bad collection declared as REJETE).
        // R24 visit-completion (TERMINE vs REFUSE) is enforced by the CALLER
        // (service-don-stock, Student 4): it only calls delivrerCertificatDon after
        // the visit reaches TERMINE. CNTS is a legacy national system; it trusts its caller.
        // The CNTS statut field starts as QUALIFICATION_EN_COURS and is never updated
        // to VALIDE by any SOAP operation — guarding on !"VALIDE" would block ALL certs.
        if ("REJETE".equals(p.getStatut())) {
            throw new CertificatRefuseException(
                    "Certificat refusé : prélèvement rejeté par le CNTS");
        }

        // Generate CERT-YYYY-NNNNNN using PostgreSQL sequence seq_certificat
        // (V1__init.sql)
        String annee = String.valueOf(LocalDate.now().getYear());
        long seq = certificatRepo.nextSequenceValue();
        String numeroCertificat = String.format("CERT-%s-%06d", annee, seq);

        LocalDate dateDon = p.getDatePrelevement(); // use declared collection date, not caller's claim

        Certificat cert = new Certificat();
        cert.setNumeroCertificat(numeroCertificat);
        cert.setNumeroDonNational(req.getNumeroDonNational());
        cert.setDonIdLocal(req.getDonIdLocal());
        cert.setCentreId(p.getCentreId()); // use declared centre, not caller's claim
        cert.setDateDon(dateDon);
        cert.setDateEmission(LocalDate.now());
        cert.setStatut("VALIDE");

        // R27 — donneurRef is accepted but NOT stored (no health or personal data)
        try {
            certificatRepo.save(cert);
            return toResponse(cert);
        } catch (DataIntegrityViolationException e) {
            // R25 — Concurrent duplicate insert: reload the existing certificate (same
            // donIdLocal)
            return certificatRepo.findByDonIdLocal(req.getDonIdLocal())
                    .map(this::toResponse)
                    .orElseThrow(
                            () -> new CertificatRefuseException("Erreur inattendue lors de l'émission du certificat"));
        }
    }

    private DelivrerCertificatDonResponse toResponse(Certificat cert) {
        try {
            DelivrerCertificatDonResponse resp = new DelivrerCertificatDonResponse();
            resp.setNumeroCertificat(cert.getNumeroCertificat());
            resp.setStatut(cert.getStatut());

            GregorianCalendar cal = GregorianCalendar.from(
                    cert.getDateEmission().atStartOfDay(ZoneId.systemDefault()));
            resp.setDateEmission(DatatypeFactory.newInstance().newXMLGregorianCalendar(cal));
            return resp;
        } catch (Exception e) {
            throw new RuntimeException("Erreur conversion date", e);
        }
    }
}

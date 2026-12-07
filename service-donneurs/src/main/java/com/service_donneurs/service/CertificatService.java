package com.service_donneurs.service;

import java.io.ByteArrayOutputStream;

import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Paragraph;
import com.lowagie.text.pdf.PdfWriter;
import com.service_donneurs.config.BloodRulesProperties;
import com.service_donneurs.config.DonorIdentityProperties;
import com.service_donneurs.dto.CertificatDonResponse;
import com.service_donneurs.dto.CertificatVerificationResponse;
import com.service_donneurs.model.CertificatStatut;
import com.service_donneurs.model.Don;
import com.service_donneurs.model.EtapeDonType;
import com.service_donneurs.repository.DonRepository;
import com.service_donneurs.repository.EtapeDonRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class CertificatService {

    private final DonRepository donRepository;
    private final EtapeDonRepository etapeDonRepository;
    private final BloodRulesProperties rules;
    private final DonorIdentityProperties donorIdentity;

    public CertificatService(
            DonRepository donRepository,
            EtapeDonRepository etapeDonRepository,
            BloodRulesProperties rules,
            DonorIdentityProperties donorIdentity) {
        this.donRepository = donRepository;
        this.etapeDonRepository = etapeDonRepository;
        this.rules = rules;
        this.donorIdentity = donorIdentity;
        if (donorIdentity.getDemoDonorSubject() == null
                || donorIdentity.getDemoDonorSubject().isBlank()
                || donorIdentity.getDemoDonorId() == null
                || donorIdentity.getDemoDonorId() <= 0) {
            throw new IllegalStateException("Identite du donneur de demonstration invalide");
        }
    }

    @Transactional(readOnly = true)
    public CertificatDonResponse getByDonId(Long donId, String userId, String userRole) {
        Don don = donRepository.findById(donId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Don introuvable"));

        if (!isAuthorized(don, userId, userRole)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN, "Accès au certificat interdit");
        }
        if (don.getEtape() != EtapeDonType.TERMINE) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Le don n'est pas terminé");
        }
        if (don.getCertificatStatut() == null) {
            throw new IllegalStateException("Statut du certificat absent pour le don " + donId);
        }

        String statut = switch (don.getCertificatStatut()) {
            case EMIS -> "EMIS";
            case A_EMETTRE -> "EN_PREPARATION";
        };
        return new CertificatDonResponse(
                don.getId(),
                statut,
                don.getNumeroCertificat(),
                don.getNumeroDonNational(),
                datePrelevement(don.getId()),
                don.getDateCertificat(),
                don.getDonneur().getPrenom() + " " + don.getDonneur().getNom(),
                maskCin(don.getDonneur().getCin()),
                don.getCentre().getNom(),
                rules.getVolumePrelevementMl(),
                "CNTS");
    }

    private java.time.LocalDate datePrelevement(Long donId) {
        return etapeDonRepository
                .findFirstByDon_IdAndEtapeOrderByDateHeureDesc(
                        donId, EtapeDonType.PRELEVEMENT)
                .map(etape -> etape.getDateHeure() == null
                        ? null
                        : etape.getDateHeure().toLocalDate())
                .orElse(null);
    }

    @Transactional(readOnly = true)
    public CertificatVerificationResponse verifierParNumero(String numero) {
        Don don = donRepository.findByNumeroCertificat(numero)
                .filter(candidate -> candidate.getEtape() == EtapeDonType.TERMINE
                        && candidate.getCertificatStatut() == CertificatStatut.EMIS)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Certificat introuvable"));

        if (don.getDateCertificat() == null || don.getCentre() == null) {
            throw new IllegalStateException(
                    "Données de vérification incomplètes pour le certificat " + numero);
        }
        return new CertificatVerificationResponse(
                true,
                don.getDateCertificat(),
                don.getCentre().getNom());
    }

    public byte[] createPdf(CertificatDonResponse certificat) {
        if (!"EMIS".equals(certificat.statut())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Le certificat n'est pas encore émis");
        }
        if (isBlank(certificat.numeroCertificat())
                || isBlank(certificat.numeroDonNational())
                || certificat.dateEmission() == null
                || isBlank(certificat.nomDonneur())
                || isBlank(certificat.cinMasque())
                || isBlank(certificat.centre())
                || isBlank(certificat.autoriteEmettrice())
                || certificat.volumeMl() <= 0) {
            throw new IllegalStateException("Données de certificat émises incomplètes");
        }

        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            Document document = new Document();
            try {
                PdfWriter.getInstance(document, output);
                document.open();
                document.add(new Paragraph("Certificat de don de sang"));
                document.add(new Paragraph("Donneur : " + certificat.nomDonneur()));
                document.add(new Paragraph("CIN : " + certificat.cinMasque()));
                document.add(new Paragraph("Numero du certificat : " + certificat.numeroCertificat()));
                document.add(new Paragraph("Numero national du don : " + certificat.numeroDonNational()));
                document.add(new Paragraph("Date d'emission : " + certificat.dateEmission()));
                document.add(new Paragraph("Centre : " + certificat.centre()));
                document.add(new Paragraph("Volume : " + certificat.volumeMl() + " ml"));
                document.add(new Paragraph("Autorite emettrice : " + certificat.autoriteEmettrice()));
            } finally {
                document.close();
            }
            return output.toByteArray();
        } catch (DocumentException exception) {
            throw new IllegalStateException("Impossible de générer le certificat PDF", exception);
        } catch (java.io.IOException exception) {
            throw new IllegalStateException("Impossible de lire le certificat PDF généré", exception);
        }
    }

    private boolean isAuthorized(Don don, String userId, String userRole) {
        boolean owner = "DONOR".equalsIgnoreCase(userRole)
                && don.getDonneur() != null
                && donorIdentity.matchesDonor(userId, don.getDonneur().getId());
        boolean staff = "STAFF_CENTRE".equalsIgnoreCase(userRole)
                || "ADMIN".equalsIgnoreCase(userRole);
        return owner || staff;
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private String maskCin(String cin) {
        if (cin == null || cin.length() < 4) {
            throw new IllegalStateException("CIN du donneur invalide pour le certificat");
        }
        return "****" + cin.substring(cin.length() - 4);
    }
}

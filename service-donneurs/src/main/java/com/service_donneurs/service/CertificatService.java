package com.service_donneurs.service;

import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.util.Objects;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Paragraph;
import com.lowagie.text.pdf.PdfWriter;
import com.service_donneurs.dto.CertificatResponse;
import com.service_donneurs.dto.CertificatVerificationResponse;
import com.service_donneurs.model.CertificatStatut;
import com.service_donneurs.model.Don;
import com.service_donneurs.model.EtapeDon;
import com.service_donneurs.model.EtapeDonType;
import com.service_donneurs.model.StatutSynchro;
import com.service_donneurs.repository.DonRepository;
import com.service_donneurs.repository.EtapeDonRepository;

@Service
@Transactional(readOnly = true)
public class CertificatService {

    private static final String ROLE_DONOR = "DONOR";
    private static final String ROLE_STAFF = "STAFF_CENTRE";
    private static final String ROLE_ADMIN = "ADMIN";

    private final DonRepository donRepository;
    private final EtapeDonRepository etapeDonRepository;

    public CertificatService(
            DonRepository donRepository,
            EtapeDonRepository etapeDonRepository) {
        this.donRepository = donRepository;
        this.etapeDonRepository = etapeDonRepository;
    }

    public CertificatResponse getCertificat(Long donId, String donneurId, String userRole) {
        Don don = getDon(donId);
        ensureFinished(don);
        ensureAccess(don, donneurId, userRole);
        return toResponse(don);
    }

    public byte[] getCertificatPdf(Long donId, String donneurId, String userRole) {
        CertificatResponse certificat = getCertificat(donId, donneurId, userRole);
        if (!"EMIS".equals(certificat.statut())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Le certificat est encore en préparation");
        }

        ByteArrayOutputStream output = new ByteArrayOutputStream();
        Document document = new Document();
        try {
            PdfWriter.getInstance(document, output);
            document.open();
            document.add(new Paragraph("Certificat de don de sang"));
            document.add(new Paragraph("Numéro du certificat: " + certificat.numeroCertificat()));
            document.add(new Paragraph("Numéro national du don: " + certificat.numeroDonNational()));
            document.add(new Paragraph("Donneur: " + certificat.donneurNom()));
            document.add(new Paragraph("CIN: " + certificat.cinMasque()));
            document.add(new Paragraph("Date du don: " + certificat.dateDon()));
            document.add(new Paragraph("Centre: " + certificat.centre()));
            document.add(new Paragraph("Volume prélevé: " + certificat.volumeMl() + " ml"));
            document.add(new Paragraph("Autorité émettrice: " + certificat.autorite()));
            document.close();
            return output.toByteArray();
        } catch (DocumentException exception) {
            if (document.isOpen()) {
                document.close();
            }
            throw new IllegalStateException("Impossible de générer le certificat PDF", exception);
        }
    }

    public CertificatVerificationResponse verifierCertificat(String numeroCertificat) {
        Don don = donRepository
                .findByNumeroCertificatAndCertificatStatut(
                        numeroCertificat,
                        CertificatStatut.EMIS)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Certificat introuvable"));

        return new CertificatVerificationResponse(
                true,
                don.getDateCertificat(),
                don.getCentre().getNom());
    }

    private Don getDon(Long donId) {
        return donRepository.findById(donId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Don introuvable"));
    }

    private void ensureFinished(Don don) {
        if (don.getEtape() != EtapeDonType.TERMINE) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Le certificat est disponible après la fin du don");
        }
    }

    private void ensureAccess(Don don, String donneurId, String userRole) {
        if (ROLE_STAFF.equals(userRole) || ROLE_ADMIN.equals(userRole)) {
            return;
        }
        if (ROLE_DONOR.equals(userRole)
                && donneurId != null
                && Objects.equals(donneurId, String.valueOf(don.getDonneur().getId()))) {
            return;
        }
        throw new ResponseStatusException(
                HttpStatus.FORBIDDEN,
                "Accès au certificat interdit");
    }

    private CertificatResponse toResponse(Don don) {
        EtapeDon prelevement = getPrelevementStep(don.getId());
        boolean emitted = don.getCertificatStatut() == CertificatStatut.EMIS;
        if (emitted
                && (don.getNumeroCertificat() == null
                        || don.getNumeroDonNational() == null
                        || don.getDateCertificat() == null)) {
            throw new IllegalStateException("Emis certificate is missing required data");
        }

        return new CertificatResponse(
                don.getId(),
                emitted ? don.getNumeroCertificat() : null,
                don.getNumeroDonNational(),
                don.getDonneur().getPrenom() + " " + don.getDonneur().getNom(),
                maskCin(don.getDonneur().getCin()),
                prelevement.getDateHeure().toLocalDate(),
                don.getCentre().getId(),
                don.getCentre().getNom(),
                readVolume(prelevement),
                "CNTS",
                emitted ? "EMIS" : "EN_PREPARATION");
    }

    private EtapeDon getPrelevementStep(Long donId) {
        return etapeDonRepository
                .findFirstByDon_IdAndEtapeOrderByDateHeureDesc(
                        donId,
                        EtapeDonType.PRELEVEMENT)
                .orElseThrow(() -> new IllegalStateException(
                        "Prelevement step not found for completed donation " + donId));
    }

    private int readVolume(EtapeDon prelevement) {
        String data = prelevement.getDonnees();
        if (data != null) {
            for (String value : data.split(",")) {
                if (value.startsWith("Volume=")) {
                    try {
                        return Integer.parseInt(value.substring("Volume=".length()));
                    } catch (NumberFormatException exception) {
                        throw new IllegalStateException("Invalid volume in prelevement history", exception);
                    }
                }
            }
        }
        throw new IllegalStateException("Volume missing from prelevement history");
    }

    private String maskCin(String cin) {
        if (cin == null || cin.length() <= 2) {
            return "**";
        }
        return "*".repeat(cin.length() - 2) + cin.substring(cin.length() - 2);
    }
}

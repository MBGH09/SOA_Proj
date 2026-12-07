package com.service_donneurs.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.service_donneurs.client.DonStockGrpcClient;
import com.service_donneurs.config.BloodRulesProperties;
import com.service_donneurs.config.DonorIdentityProperties;
import com.service_donneurs.dto.CentreResponse;
import com.service_donneurs.dto.DonResponse;
import com.service_donneurs.dto.DonStartRequest;
import com.service_donneurs.dto.DonneurResponse;
import com.service_donneurs.dto.EligibilityResponse;
import com.service_donneurs.dto.EntretienRequest;
import com.service_donneurs.dto.EtapeDonResponse;
import com.service_donneurs.dto.PrelevementRequest;
import com.service_donneurs.dto.ReceptionRequest;
import com.service_donneurs.dto.RendezVousResponse;
import com.service_donneurs.dto.ReposRequest;
import com.service_donneurs.model.Centre;
import com.service_donneurs.model.CertificatStatut;
import com.service_donneurs.model.DecisionDon;
import com.service_donneurs.model.Don;
import com.service_donneurs.model.Donneur;
import com.service_donneurs.model.EtapeDon;
import com.service_donneurs.model.EtapeDonType;
import com.service_donneurs.model.RendezVous;
import com.service_donneurs.model.StatutSynchro;
import com.service_donneurs.repository.AjournementRepository;
import com.service_donneurs.repository.CentreRepository;
import com.service_donneurs.repository.DonRepository;
import com.service_donneurs.repository.DonneurRepository;
import com.service_donneurs.repository.EtapeDonRepository;
import com.service_donneurs.repository.RendezVousRepository;
import tn.iit.blood.donstock.v1.DelivrerCertificatResponse;
import tn.iit.blood.donstock.v1.EnregistrerPrelevementResponse;

@Service
@Transactional
public class DonService {

        private static final Logger log = LoggerFactory.getLogger(DonService.class);
     
        private final BloodRulesProperties rules;
        private final DonStockGrpcClient donStockGrpcClient;
        private final DonRepository donRepository;
        private final EtapeDonRepository etapeDonRepository;

        private final DonneurRepository donneurRepository;
        private final CentreRepository centreRepository;
        private final RendezVousRepository rendezVousRepository;

        private final EligibilityService eligibilityService;
        private final AjournementRepository ajournementRepository;
        private final DonorIdentityProperties donorIdentity;

        public DonService(
                        DonRepository donRepository,
                        EtapeDonRepository etapeDonRepository,
                        DonneurRepository donneurRepository,
                        CentreRepository centreRepository,
                        RendezVousRepository rendezVousRepository,
                        EligibilityService eligibilityService,
                        AjournementRepository ajournementRepository,
                        BloodRulesProperties rules,
                        DonStockGrpcClient donStockGrpcClient,
                        DonorIdentityProperties donorIdentity) {

                this.donStockGrpcClient = donStockGrpcClient;
                this.donRepository = donRepository;
                this.etapeDonRepository = etapeDonRepository;
                this.donneurRepository = donneurRepository;
                this.centreRepository = centreRepository;
                this.rendezVousRepository = rendezVousRepository;
                this.eligibilityService = eligibilityService;
                this.ajournementRepository = ajournementRepository;
                this.rules = rules;
                this.donorIdentity = donorIdentity;
        }

        public Don startDon(DonStartRequest request) {
                if (request == null
                                || request.donneurId() == null
                                || request.centreId() == null
                                || request.cin() == null
                                || !request.cin().matches("[0-9]{8}")) {
                        throw new ResponseStatusException(
                                        HttpStatus.BAD_REQUEST,
                                        "Donneur, centre et CIN valides obligatoires");
                }

                Donneur donneur = donneurRepository
                                .findById(request.donneurId())
                                .orElseThrow(() -> new ResponseStatusException(
                                                HttpStatus.NOT_FOUND,
                                                "Donneur introuvable"));

                Centre centre = centreRepository
                                .findById(request.centreId())
                                .orElseThrow(() -> new ResponseStatusException(
                                                HttpStatus.NOT_FOUND,
                                                "Centre introuvable"));

                if (!donneur.getCin().equals(request.cin())) {

                        throw new ResponseStatusException(
                                        HttpStatus.CONFLICT,
                                        "CIN incorrect");
                }
                EligibilityResponse result = eligibilityService.verifier(
                                donneur,
                                hasActiveDeferral(
                                                donneur.getId()));

                if (!result.eligible()) {

                        throw new ResponseStatusException(
                                        HttpStatus.CONFLICT,
                                        result.motif());
                }
                Don don = new Don();

                don.setDonneur(donneur);
                don.setCentre(centre);

                don.setEtape(
                                EtapeDonType.ACCUEIL);

                don.setStatutSynchro(
                                StatutSynchro.A_SYNCHRONISER);

                don.setCertificatStatut(
                                CertificatStatut.A_EMETTRE);

                if (request.rendezVousId() != null) {

                        RendezVous rendezVous = rendezVousRepository
                                        .findByIdForUpdate(request.rendezVousId())
                                        .orElseThrow(() -> new ResponseStatusException(
                                                        HttpStatus.NOT_FOUND,
                                                        "Rendez-vous introuvable"));

                        if (rendezVous.getDonneur() == null
                                        || !Objects.equals(donneur.getId(), rendezVous.getDonneur().getId())) {
                                        throw new ResponseStatusException(
                                                        HttpStatus.CONFLICT,
                                                        "Le rendez-vous n'appartient pas à ce donneur");
                        }
                        if (rendezVous.getCentre() == null
                                        || !Objects.equals(centre.getId(), rendezVous.getCentre().getId())) {
                                        throw new ResponseStatusException(
                                                        HttpStatus.CONFLICT,
                                                        "Le rendez-vous ne correspond pas à ce centre");
                        }
                        if (!"PLANIFIE".equals(rendezVous.getStatut())) {
                                        throw new ResponseStatusException(
                                                        HttpStatus.CONFLICT,
                                                        "Le rendez-vous n'est pas dans l'état PLANIFIE");
                        }
                        if (donRepository.existsByRendezVous_Id(request.rendezVousId())) {
                                        throw new ResponseStatusException(
                                                        HttpStatus.CONFLICT,
                                                        "Une visite existe déjà pour ce rendez-vous");
                        }

                        don.setRendezVous(rendezVous);
                }

                don = donRepository.save(don);

                saveStep(
                                don,
                                EtapeDonType.ACCUEIL,
                                request.questionnaire());

                return don;
        }

        public Don getDon(Long id) {

                return donRepository.findById(id)
                                .orElseThrow(() -> new ResponseStatusException(
                                                HttpStatus.NOT_FOUND,
                                                "Don introuvable"));
        }

        public DonResponse getDonResponse(Long id) {
                return toResponse(getDon(id));
        }

        /**
         * Authorized visit list with the optional filters of the contract. A
         * donor only ever receives their own visits; staff and admins may filter
         * by donor, centre, opening day and current step.
         */
        public List<DonResponse> search(
                        Long donneurId,
                        Long centreId,
                        LocalDate date,
                        String etape,
                        String userId,
                        String userRole) {

                EtapeDonType etapeFiltre = parseEtape(etape);

                List<Don> dons;
                if (isStaff(userRole)) {
                        dons = donRepository.findAll();
                } else if ("DONOR".equalsIgnoreCase(userRole)) {
                        Long ownId = donorIdentity.resolveDonorId(userId)
                                        .orElseThrow(() -> new ResponseStatusException(
                                                        HttpStatus.FORBIDDEN,
                                                        "Accès aux visites interdit"));
                        dons = donRepository.findByDonneur_Id(ownId);
                } else {
                        throw new ResponseStatusException(
                                        HttpStatus.FORBIDDEN,
                                        "Accès aux visites interdit");
                }

                return dons.stream()
                                .filter(don -> donneurId == null
                                                || (don.getDonneur() != null
                                                                && donneurId.equals(don.getDonneur().getId())))
                                .filter(don -> centreId == null
                                                || (don.getCentre() != null
                                                                && centreId.equals(don.getCentre().getId())))
                                .filter(don -> date == null
                                                || (dateDebut(don) != null
                                                                && date.equals(dateDebut(don).toLocalDate())))
                                .filter(don -> etapeFiltre == null || etapeFiltre == don.getEtape())
                                .sorted(Comparator.comparing(
                                                this::dateDebut,
                                                Comparator.nullsLast(Comparator.reverseOrder())))
                                .map(this::toResponse)
                                .toList();
        }

        /**
         * Completes the reception of a visit already opened at {@code ACCUEIL}:
         * checks the CIN, records the questionnaire and moves the visit to the
         * medical interview (R6).
         */
        public Don reception(Long id, ReceptionRequest request) {
                if (request == null
                                || request.cin() == null
                                || !request.cin().matches("[0-9]{8}")) {
                        throw new ResponseStatusException(
                                        HttpStatus.BAD_REQUEST,
                                        "CIN valide obligatoire");
                }

                Don don = getDon(id);
                if (don.getEtape() != EtapeDonType.ACCUEIL) {
                        throw new ResponseStatusException(
                                        HttpStatus.CONFLICT,
                                        "Etape invalide");
                }
                if (don.getDonneur() == null
                                || !request.cin().equals(don.getDonneur().getCin())) {
                        throw new ResponseStatusException(
                                        HttpStatus.CONFLICT,
                                        "CIN incorrect");
                }

                if (request.questionnaire() != null) {
                        etapeDonRepository
                                        .findFirstByDon_IdAndEtapeOrderByDateHeureDesc(
                                                        id, EtapeDonType.ACCUEIL)
                                        .ifPresent(step -> {
                                                step.setDonnees(request.questionnaire());
                                                etapeDonRepository.save(step);
                                        });
                }

                don.setEtape(EtapeDonType.ENTRETIEN_MEDICAL);
                return donRepository.save(don);
        }

        public DonResponse toResponse(Don don) {
                Donneur donneur = don.getDonneur();
                Centre centre = don.getCentre();
                RendezVous rendezVous = don.getRendezVous();

                RendezVousResponse rendezVousResponse = null;
                if (rendezVous != null) {
                        rendezVousResponse = new RendezVousResponse(
                                        rendezVous.getId(),
                                        donneur == null ? null : donneur.getId(),
                                        centre == null ? null : centre.getId(),
                                        rendezVous.getCreneau() == null
                                                        ? null
                                                        : rendezVous.getCreneau().getId(),
                                        rendezVous.getCanal(),
                                        rendezVous.getStatut(),
                                        donneur == null
                                                        ? null
                                                        : (donneur.getPrenom() + " " + donneur.getNom()).trim(),
                                        centre == null ? null : centre.getNom(),
                                        rendezVous.getCreneau() == null
                                                        ? null
                                                        : rendezVous.getCreneau().getDebut(),
                                        rendezVous.getCreneau() == null
                                                        ? null
                                                        : rendezVous.getCreneau().getFin());
                }

                return new DonResponse(
                                don.getId(),
                                dateDebut(don),
                                donneur == null ? null : DonneurResponse.from(donneur),
                                centre == null
                                                ? null
                                                : new CentreResponse(
                                                                centre.getId(),
                                                                centre.getNom(),
                                                                centre.getType(),
                                                                centre.getVille(),
                                                                centre.getDateDebut(),
                                                                centre.getDateFin()),
                                rendezVousResponse,
                                don.getEtape() == null ? null : don.getEtape().name(),
                                don.getDecision() == null ? null : don.getDecision().name(),
                                don.getStatutSynchro() == null ? null : don.getStatutSynchro().name(),
                                don.getNumeroDonNational(),
                                don.getCertificatStatut() == null
                                                ? null
                                                : don.getCertificatStatut().name(),
                                don.getNumeroCertificat(),
                                don.getDateCertificat());
        }

        private LocalDateTime dateDebut(Don don) {
                if (don.getId() == null) {
                        return null;
                }
                return etapeDonRepository
                                .findFirstByDon_IdAndEtapeOrderByDateHeureDesc(
                                                don.getId(), EtapeDonType.ACCUEIL)
                                .map(EtapeDon::getDateHeure)
                                .orElse(null);
        }

        private EtapeDonType parseEtape(String etape) {
                if (etape == null || etape.isBlank()) {
                        return null;
                }
                try {
                        return EtapeDonType.valueOf(etape.trim().toUpperCase());
                } catch (IllegalArgumentException exception) {
                        throw new ResponseStatusException(
                                        HttpStatus.BAD_REQUEST,
                                        "Etape invalide");
                }
        }

        private static boolean isStaff(String userRole) {
                return "STAFF_CENTRE".equalsIgnoreCase(userRole)
                                || "ADMIN".equalsIgnoreCase(userRole);
        }

        public List<EtapeDonResponse> getEtapes(Long donId, String userRole) {
                if (!"STAFF_CENTRE".equalsIgnoreCase(userRole)
                                && !"ADMIN".equalsIgnoreCase(userRole)) {
                        throw new ResponseStatusException(
                                        HttpStatus.FORBIDDEN,
                                        "Consultation de l'historique réservée au personnel");
                }

                getDon(donId);
                return etapeDonRepository.findByDon_IdOrderByDateHeureAsc(donId)
                                .stream()
                                .map(etape -> new EtapeDonResponse(
                                                etape.getId(),
                                                etape.getEtape(),
                                                etape.getDateHeure(),
                                                etape.getDonnees()))
                                .toList();
        }

        public Don entretien(
                        Long id,
                        EntretienRequest request) {

                Don don = getDon(id);

                // The interview follows reception: a visit opened directly at
                // ACCUEIL (legacy POST /dons) or completed at reception
                // (POST /dons/{id}/reception, now ENTRETIEN_MEDICAL) may both
                // receive the medical decision.
                if (don.getEtape() != EtapeDonType.ACCUEIL
                                && don.getEtape() != EtapeDonType.ENTRETIEN_MEDICAL) {

                        throw new ResponseStatusException(
                                        HttpStatus.CONFLICT,
                                        "Etape invalide");
                }

                don.setDecision(request.decision());

                saveStep(
                                don,
                                EtapeDonType.ENTRETIEN_MEDICAL,
                                "TA=" + request.tension()
                                                + ",Hb=" + request.hemoglobine()
                                                + ",Decision=" + request.decision());

                if (request.decision() == DecisionDon.INAPTE) {

                        don.setEtape(EtapeDonType.REFUSE);
                        if (don.getRendezVous() != null) {
                                RendezVous rendezVous = don.getRendezVous();
                                rendezVous.setStatut("TERMINE");
                                rendezVousRepository.save(rendezVous);
                        }

                        return donRepository.save(don);
                }
                if (request.decision() == null) {

                        throw new ResponseStatusException(
                                        HttpStatus.BAD_REQUEST,
                                        "Decision obligatoire");
                }
                don.setEtape(
                                EtapeDonType.ENTRETIEN_MEDICAL);

                return donRepository.save(don);
        }

    public Don prelevement(
            Long id,
            PrelevementRequest request) {

        Don don = getDon(id);

        if (don.getEtape()
                != EtapeDonType.ENTRETIEN_MEDICAL) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Etape invalide");
        }

        if (request.volume() == null
                || !request.volume().equals(rules.getVolumePrelevementMl())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Le volume doit etre " + rules.getVolumePrelevementMl() + " ml");
        }

        don.setEtape(
                EtapeDonType.PRELEVEMENT);

        LocalDateTime datePrelevement = LocalDateTime.now();
        saveStep(
                don,
                EtapeDonType.PRELEVEMENT,
                "Volume=" + request.volume()
                        + ",Duree=" + request.dureeMinutes(),
                datePrelevement);

        donRepository.save(don);
        synchroniserPrelevement(don, datePrelevement.toLocalDate(), request.volume());
        return donRepository.save(don);
    }

        public Don repos(
                        Long id,
                        ReposRequest request) {

                Don don = getDon(id);

                if (don.getEtape() != EtapeDonType.PRELEVEMENT) {

                        throw new ResponseStatusException(
                                        HttpStatus.CONFLICT,
                                        "Etape invalide");
                }

                if (request == null
                                || request.dureeMinutes() == null
                                || request.dureeMinutes() < 0) {
                        throw new ResponseStatusException(
                                        HttpStatus.BAD_REQUEST,
                                        "Durée du repos obligatoire et non négative");
                }

                EtapeDon prelevement = getPrelevementStep(don.getId());
                LocalDateTime datePrelevement = prelevement.getDateHeure();
                if (datePrelevement == null) {
                        throw new IllegalStateException(
                                        "Prelevement timestamp missing for donation " + don.getId());
                }

                LocalDateTime maintenant = LocalDateTime.now();
                if (maintenant.isBefore(datePrelevement.plusMinutes(
                                rules.getReposMinMinutes()))) {
                        throw new ResponseStatusException(
                                        HttpStatus.CONFLICT,
                                        "Repos minimum "
                                                        + rules.getReposMinMinutes()
                                                        + " minutes");
                }

                saveStep(
                                don,
                                EtapeDonType.REPOS,
                                "Repos=" + Duration.between(datePrelevement, maintenant).toMinutes(),
                                maintenant);

                don.setEtape(
                                EtapeDonType.TERMINE);

                if (Boolean.TRUE.equals(don.getDonneur().getPremierDon())) {
                        don.getDonneur().setPremierDon(false);
                }

                if (don.getRendezVous() != null) {

                        don.getRendezVous()
                                        .setStatut("TERMINE");

                        rendezVousRepository.save(
                                        don.getRendezVous());
                }

                don = donRepository.save(don);
                emettreCertificat(don);
                return donRepository.save(don);
        }

        public void retryPrelevementSynchronization(Long donId) {
                Don don = getDon(donId);
                if (don.getStatutSynchro() != StatutSynchro.A_SYNCHRONISER
                        || (don.getEtape() != EtapeDonType.PRELEVEMENT
                                && don.getEtape() != EtapeDonType.TERMINE)) {
                        return;
                }

                EtapeDon prelevement = getPrelevementStep(donId);
                synchroniserPrelevement(
                        don,
                        prelevement.getDateHeure().toLocalDate(),
                        rules.getVolumePrelevementMl());
                donRepository.save(don);
        }

        public void retryCertificat(Long donId) {
                Don don = getDon(donId);
                if (don.getEtape() != EtapeDonType.TERMINE
                        || don.getStatutSynchro() != StatutSynchro.SYNCHRONISE
                        || don.getCertificatStatut() != CertificatStatut.A_EMETTRE) {
                        return;
                }

                emettreCertificat(don);
                donRepository.save(don);
        }

        private void synchroniserPrelevement(
                Don don,
                LocalDate datePrelevement,
                int volumeMl) {

                if (don.getStatutSynchro() == StatutSynchro.SYNCHRONISE) {
                        return;
                }

                Optional<EnregistrerPrelevementResponse> response =
                        donStockGrpcClient.enregistrerPrelevement(don, datePrelevement, volumeMl);
                if (response.isEmpty()) {
                        don.setStatutSynchro(StatutSynchro.A_SYNCHRONISER);
                        return;
                }

                String numeroDonNational = response.get().getNumeroDonNational();
                if (numeroDonNational.isBlank()) {
                        throw new IllegalStateException(
                                "Don & Stock returned an empty national donation number");
                }

                don.setNumeroDonNational(numeroDonNational);
                don.setStatutSynchro(StatutSynchro.SYNCHRONISE);
        }

        private void emettreCertificat(Don don) {
                if (don.getEtape() != EtapeDonType.TERMINE
                        || don.getStatutSynchro() != StatutSynchro.SYNCHRONISE
                        || don.getCertificatStatut() == CertificatStatut.EMIS) {
                        return;
                }

                EtapeDon prelevement = getPrelevementStep(don.getId());
                Optional<DelivrerCertificatResponse> response =
                        donStockGrpcClient.delivrerCertificat(
                                don,
                                prelevement.getDateHeure().toLocalDate());
                if (response.isEmpty()) {
                        don.setCertificatStatut(CertificatStatut.A_EMETTRE);
                        return;
                }

                DelivrerCertificatResponse certificat = response.get();
                if (!"VALIDE".equalsIgnoreCase(certificat.getStatut())
                        || certificat.getNumeroCertificat().isBlank()) {
                        throw new IllegalStateException(
                                "Don & Stock returned an invalid donation certificate");
                }

                LocalDate dateEmission;
                try {
                        dateEmission = LocalDate.parse(certificat.getDateEmission());
                } catch (DateTimeParseException exception) {
                        throw new IllegalStateException(
                                "Don & Stock returned an invalid certificate issue date",
                                exception);
                }

                don.setNumeroCertificat(certificat.getNumeroCertificat());
                don.setDateCertificat(dateEmission);
                don.setCertificatStatut(CertificatStatut.EMIS);
        }

        private EtapeDon getPrelevementStep(Long donId) {
                return etapeDonRepository
                        .findFirstByDon_IdAndEtapeOrderByDateHeureDesc(
                                donId,
                                EtapeDonType.PRELEVEMENT)
                        .orElseThrow(() -> new IllegalStateException(
                                "Prelevement step not found for completed donation " + donId));
        }

        private EtapeDon saveStep(
                        Don don,
                        EtapeDonType etape,
                        String donnees) {

                return saveStep(don, etape, donnees, LocalDateTime.now());
        }

        private EtapeDon saveStep(
                        Don don,
                        EtapeDonType etape,
                        String donnees,
                        LocalDateTime dateHeure) {

                EtapeDon historique = new EtapeDon();

                historique.setDon(don);
                historique.setEtape(etape);
                historique.setDateHeure(dateHeure);
                historique.setDonnees(donnees);

                return etapeDonRepository.save(historique);
        }

        private boolean hasActiveDeferral(
                        Long donneurId) {

                return ajournementRepository
                                .findByDonneurId(donneurId)
                                .stream()
                                .anyMatch(a ->

                                !a.getDateDebut()
                                                .isAfter(LocalDate.now())

                                                &&

                                                !a.getDateFin()
                                                                .isBefore(LocalDate.now()));
        }
}
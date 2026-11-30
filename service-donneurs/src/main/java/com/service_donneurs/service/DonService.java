package com.service_donneurs.service;

import java.time.LocalDate;
import java.time.LocalDateTime;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.service_donneurs.config.BloodRulesProperties;
import com.service_donneurs.dto.DonStartRequest;
import com.service_donneurs.dto.EligibilityResponse;
import com.service_donneurs.dto.EntretienRequest;
import com.service_donneurs.dto.PrelevementRequest;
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

@Service
@Transactional
public class DonService {

     
        private final BloodRulesProperties rules;
        private final DonRepository donRepository;
        private final EtapeDonRepository etapeDonRepository;

        private final DonneurRepository donneurRepository;
        private final CentreRepository centreRepository;
        private final RendezVousRepository rendezVousRepository;

        private final EligibilityService eligibilityService;
        private final AjournementRepository ajournementRepository;

        public DonService(
                        DonRepository donRepository,
                        EtapeDonRepository etapeDonRepository,
                        DonneurRepository donneurRepository,
                        CentreRepository centreRepository,
                        RendezVousRepository rendezVousRepository,
                        EligibilityService eligibilityService,
                        AjournementRepository ajournementRepository,
                        BloodRulesProperties rules) {

                this.donRepository = donRepository;
                this.etapeDonRepository = etapeDonRepository;
                this.donneurRepository = donneurRepository;
                this.centreRepository = centreRepository;
                this.rendezVousRepository = rendezVousRepository;
                this.eligibilityService = eligibilityService;
                this.ajournementRepository = ajournementRepository;
                this.rules = rules;
        }

        public Don startDon(DonStartRequest request) {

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
                                        .findById(request.rendezVousId())
                                        .orElseThrow(() -> new ResponseStatusException(
                                                        HttpStatus.NOT_FOUND,
                                                        "Rendez-vous introuvable"));

                        // S3-08: verify ownership — the appointment must belong to
                        // this donor and this centre, otherwise a staff member could
                        // link another donor's booking and corrupt it at repos step.
                        if (!donneur.getId().equals(rendezVous.getDonneur().getId())) {
                                throw new ResponseStatusException(
                                                HttpStatus.CONFLICT,
                                                "Le rendez-vous n'appartient pas à ce donneur");
                        }
                        if (!centre.getId().equals(rendezVous.getCentre().getId())) {
                                throw new ResponseStatusException(
                                                HttpStatus.CONFLICT,
                                                "Le rendez-vous ne correspond pas à ce centre");
                        }
                        if (!"PLANIFIE".equals(rendezVous.getStatut())) {
                                throw new ResponseStatusException(
                                                HttpStatus.CONFLICT,
                                                "Le rendez-vous n'est pas dans l'état PLANIFIE");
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

        public Don entretien(
                        Long id,
                        EntretienRequest request) {

                Don don = getDon(id);

                if (don.getEtape() != EtapeDonType.ACCUEIL) {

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

    if (!request.volume()
        .equals(rules.getVolumePrelevementMl())) {

    throw new ResponseStatusException(
            HttpStatus.CONFLICT,
            "Le volume doit etre "
                    + rules.getVolumePrelevementMl()
                    + " ml");
}

        don.setEtape(
                EtapeDonType.PRELEVEMENT);

        saveStep(
                don,
                EtapeDonType.PRELEVEMENT,
                "Volume=" + request.volume()
                        + ",Duree=" + request.dureeMinutes());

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

             if (request.dureeMinutes()
        < rules.getReposMinMinutes()) {

    throw new ResponseStatusException(
            HttpStatus.CONFLICT,
            "Repos minimum "
                    + rules.getReposMinMinutes()
                    + " minutes");
}

                saveStep(
                                don,
                                EtapeDonType.REPOS,
                                "Repos=" + request.dureeMinutes());

                don.setEtape(
                                EtapeDonType.TERMINE);

                // R2: once the first donation is complete the donor is no longer a
                // first-time donor, so the age-65 restriction no longer applies.
                if (Boolean.TRUE.equals(don.getDonneur().getPremierDon())) {
                        don.getDonneur().setPremierDon(false);
                }

                if (don.getRendezVous() != null) {

                        don.getRendezVous()
                                        .setStatut("TERMINE");

                        rendezVousRepository.save(
                                        don.getRendezVous());
                }

                return donRepository.save(don);
        }

        private void saveStep(
                        Don don,
                        EtapeDonType etape,
                        String donnees) {

                EtapeDon historique = new EtapeDon();

                historique.setDon(don);
                historique.setEtape(etape);
                historique.setDateHeure(LocalDateTime.now());
                historique.setDonnees(donnees);

                etapeDonRepository.save(historique);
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
package com.service_donneurs.service;

import com.service_donneurs.dto.EligibilityResponse;
import com.service_donneurs.dto.RendezVousRequest;
import com.service_donneurs.dto.RendezVousResponse;
import com.service_donneurs.config.DonorIdentityProperties;
import com.service_donneurs.model.Centre;
import com.service_donneurs.model.Creneau;
import com.service_donneurs.model.Donneur;
import com.service_donneurs.model.RendezVous;
import com.service_donneurs.repository.AjournementRepository;
import com.service_donneurs.repository.CentreRepository;
import com.service_donneurs.repository.CreneauRepository;
import com.service_donneurs.repository.DonneurRepository;
import com.service_donneurs.repository.RendezVousRepository;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;

@Service
public class RendezVousService {

    private final RendezVousRepository rendezVousRepository;
    private final DonneurRepository donneurRepository;
    private final CentreRepository centreRepository;
    private final CreneauRepository creneauRepository;
    private final EligibilityService eligibilityService;
    private final AjournementRepository ajournementRepository;
    private final DonorIdentityProperties donorIdentity;

    public RendezVousService(
            RendezVousRepository rendezVousRepository,
            DonneurRepository donneurRepository,
            CentreRepository centreRepository,
            CreneauRepository creneauRepository,
            EligibilityService eligibilityService,
            AjournementRepository ajournementRepository,
            DonorIdentityProperties donorIdentity) {

        this.rendezVousRepository = rendezVousRepository;
        this.donneurRepository = donneurRepository;
        this.centreRepository = centreRepository;
        this.creneauRepository = creneauRepository;
        this.eligibilityService = eligibilityService;
        this.ajournementRepository = ajournementRepository;
        this.donorIdentity = donorIdentity;
    }

    public List<RendezVousResponse> getAll() {

        return rendezVousRepository.findAll()
                .stream()
                .map(this::toResponse)
                .toList();
    }

    public RendezVousResponse getById(Long id) {

        RendezVous rdv = rendezVousRepository.findById(id)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Rendez-vous introuvable"));

        return toResponse(rdv);
    }

    public List<RendezVousResponse> getByDonneur(Long donneurId) {

        return rendezVousRepository.findByDonneurId(donneurId)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    public RendezVousResponse create(
            RendezVousRequest request,
            String userId,
            String userRole) {

        if (request == null || request.donneurId() == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Donneur obligatoire");
        }
        requireDonorAccess(request.donneurId(), userId, userRole);

        Donneur donneur = donneurRepository
                .findById(request.donneurId())
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Donneur introuvable"));

        Centre centre = centreRepository
                .findById(request.centreId())
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Centre introuvable"));

        Creneau creneau = creneauRepository
                .findById(request.creneauId())
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Créneau introuvable"));

        // Canal obligatoire
        if (request.canal() == null
                || request.canal().isBlank()) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Canal obligatoire");
        }

        // Le créneau doit appartenir au centre choisi
        if (!creneau.getCentre()
                .getId()
                .equals(centre.getId())) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Le créneau ne correspond pas au centre");
        }

        // Vérification des ajournements actifs
        EligibilityResponse eligibility =
                eligibilityService.verifier(
                        donneur,
                        hasActiveDeferral(
                                donneur.getId()));

        if (!eligibility.eligible()) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    eligibility.motif());
        }

        // Vérification de la capacité
        long planifies =
                rendezVousRepository
                        .countByCreneauIdAndStatut(
                                creneau.getId(),
                                "PLANIFIE");

        if (planifies >= creneau.getCapacite()) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Créneau complet");
        }

        // Un seul rendez-vous planifié par jour
        List<RendezVous> rdvs =
                rendezVousRepository
                        .findByDonneurIdAndStatut(
                                donneur.getId(),
                                "PLANIFIE");

        boolean dejaReserve =
                rdvs.stream()
                        .anyMatch(r ->
                                r.getCreneau()
                                 .getDebut()
                                 .toLocalDate()
                                 .equals(
                                         creneau.getDebut()
                                                .toLocalDate()));

        if (dejaReserve) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Un rendez-vous existe déjà ce jour");
        }

        RendezVous rdv = new RendezVous();

        rdv.setDonneur(donneur);
        rdv.setCentre(centre);
        rdv.setCreneau(creneau);

        rdv.setCanal(request.canal());
        rdv.setStatut("PLANIFIE");

        return toResponse(
                rendezVousRepository.save(rdv));
    }

    public RendezVousResponse annuler(Long id, String userId, String userRole) {

        RendezVous rdv = rendezVousRepository.findById(id)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Rendez-vous introuvable"));

        requireDonorAccess(
                rdv.getDonneur() == null ? null : rdv.getDonneur().getId(),
                userId,
                userRole);
        rdv.setStatut("ANNULE");

        return toResponse(
                rendezVousRepository.save(rdv));
    }

    public void delete(Long id, String userId, String userRole) {
        RendezVous rdv = rendezVousRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Rendez-vous introuvable"));
        requireDonorAccess(
                rdv.getDonneur() == null ? null : rdv.getDonneur().getId(),
                userId,
                userRole);
        rendezVousRepository.delete(rdv);
    }

    private void requireDonorAccess(Long donneurId, String userId, String userRole) {
        boolean staff = "STAFF_CENTRE".equalsIgnoreCase(userRole)
                || "ADMIN".equalsIgnoreCase(userRole);
        boolean owner = "DONOR".equalsIgnoreCase(userRole)
                && donorIdentity.matchesDonor(userId, donneurId);
        if (!staff && !owner) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Modification du rendez-vous interdite");
        }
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

    private RendezVousResponse toResponse(
            RendezVous rendezVous) {

        return new RendezVousResponse(

                rendezVous.getId(),

                rendezVous.getDonneur() == null
                        ? null
                        : rendezVous.getDonneur().getId(),

                rendezVous.getCentre() == null
                        ? null
                        : rendezVous.getCentre().getId(),

                rendezVous.getCreneau() == null
                        ? null
                        : rendezVous.getCreneau().getId(),

                rendezVous.getCanal(),

                rendezVous.getStatut());
    }
}
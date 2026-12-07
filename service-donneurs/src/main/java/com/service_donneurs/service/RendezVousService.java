package com.service_donneurs.service;

import com.service_donneurs.dto.EligibilityResponse;
import com.service_donneurs.dto.RendezVousMoveRequest;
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
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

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

    public List<RendezVousResponse> getAll(String userId, String userRole) {
        return search(userId, userRole, null, null, null, null);
    }

    /**
     * Authorized list with the optional filters of the contract. A donor can
     * never widen the list beyond their own appointments.
     */
    public List<RendezVousResponse> search(
            String userId,
            String userRole,
            Long donneurId,
            Long centreId,
            LocalDate date,
            String statut) {

        List<RendezVous> rendezVous;
        if (isStaff(userRole)) {
            rendezVous = rendezVousRepository.findAll();
        } else if ("DONOR".equalsIgnoreCase(userRole)) {
            Long ownId = donorIdentity.resolveDonorId(userId)
                    .orElseThrow(this::forbiddenAccess);
            rendezVous = rendezVousRepository.findByDonneurId(ownId);
        } else {
            throw forbiddenAccess();
        }

        return rendezVous
                .stream()
                .filter(rdv -> donneurId == null
                        || (rdv.getDonneur() != null
                                && donneurId.equals(rdv.getDonneur().getId())))
                .filter(rdv -> centreId == null
                        || (rdv.getCentre() != null
                                && centreId.equals(rdv.getCentre().getId())))
                .filter(rdv -> date == null
                        || (rdv.getCreneau() != null
                                && rdv.getCreneau().getDebut() != null
                                && date.equals(rdv.getCreneau().getDebut().toLocalDate())))
                .filter(rdv -> statut == null
                        || statut.isBlank()
                        || statut.equalsIgnoreCase(rdv.getStatut()))
                .map(this::toResponse)
                .toList();
    }

    public RendezVousResponse getById(Long id, String userId, String userRole) {

        RendezVous rdv = rendezVousRepository.findById(id)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Rendez-vous introuvable"));

        requireDonorAccess(
                rdv.getDonneur() == null ? null : rdv.getDonneur().getId(),
                userId,
                userRole);
        return toResponse(rdv);
    }

    public List<RendezVousResponse> getByDonneur(
            Long donneurId,
            String userId,
            String userRole) {
        requireDonorAccess(donneurId, userId, userRole);

        return rendezVousRepository.findByDonneurId(donneurId)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public RendezVousResponse create(
            RendezVousRequest request,
            String userId,
            String userRole) {

        if (request == null
                || request.donneurId() == null
                || request.centreId() == null
                || request.creneauId() == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Donneur, centre et créneau obligatoires");
        }
        requireDonorAccess(request.donneurId(), userId, userRole);

        Donneur donneur = donneurRepository
                .findByIdForUpdate(request.donneurId())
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
                .findByIdForUpdate(request.creneauId())
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Créneau introuvable"));

        if (!"EN_LIGNE".equals(request.canal())
                && !"SUR_PLACE".equals(request.canal())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Canal invalide");
        }

        if (creneau.getCentre() == null
                || !Objects.equals(creneau.getCentre().getId(), centre.getId())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Le créneau ne correspond pas au centre");
        }

        validateBooking(donneur, creneau, null);

        RendezVous rdv = new RendezVous();

        rdv.setDonneur(donneur);
        rdv.setCentre(centre);
        rdv.setCreneau(creneau);

        rdv.setCanal(request.canal());
        rdv.setStatut("PLANIFIE");

        return toResponse(
                rendezVousRepository.save(rdv));
    }

    @Transactional
    public RendezVousResponse deplacer(
            Long id,
            RendezVousMoveRequest request,
            String userId,
            String userRole) {
        if (request == null || request.creneauId() == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Nouveau créneau obligatoire");
        }

        RendezVous rdv = rendezVousRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Rendez-vous introuvable"));

        Long donneurId = rdv.getDonneur() == null ? null : rdv.getDonneur().getId();
        requireDonorAccess(donneurId, userId, userRole);
        Donneur donneur = donneurRepository.findByIdForUpdate(donneurId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Donneur introuvable"));
        if (!"PLANIFIE".equals(rdv.getStatut())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Seul un rendez-vous planifié peut être déplacé");
        }
        if (rdv.getCreneau() == null
                || Objects.equals(rdv.getCreneau().getId(), request.creneauId())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Choisissez un créneau différent");
        }

        Creneau nouveauCreneau = creneauRepository
                .findByIdForUpdate(request.creneauId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Créneau introuvable"));
        if (nouveauCreneau.getCentre() == null) {
            throw new IllegalStateException(
                    "Créneau sans centre: " + nouveauCreneau.getId());
        }

        validateBooking(donneur, nouveauCreneau, rdv.getId());

        rdv.setCreneau(nouveauCreneau);
        rdv.setCentre(nouveauCreneau.getCentre());
        return toResponse(rendezVousRepository.save(rdv));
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

    /**
     * A donor who did not turn up: PLANIFIE to ABSENT. Reserved to staff and
     * admins; any other current state is a 409.
     */
    public RendezVousResponse marquerAbsent(Long id, String userRole) {
        if (!isStaff(userRole)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Marquage d'absence réservé au personnel");
        }
        RendezVous rdv = rendezVousRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Rendez-vous introuvable"));
        if (!"PLANIFIE".equals(rdv.getStatut())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Le rendez-vous n'est plus dans l'état PLANIFIE");
        }
        rdv.setStatut("ABSENT");
        return toResponse(rendezVousRepository.save(rdv));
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
        boolean staff = isStaff(userRole);
        boolean owner = "DONOR".equalsIgnoreCase(userRole)
                && donorIdentity.matchesDonor(userId, donneurId);
        if (!staff && !owner) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Accès au rendez-vous interdit");
        }
    }

    private boolean isStaff(String userRole) {
        return "STAFF_CENTRE".equalsIgnoreCase(userRole)
                || "ADMIN".equalsIgnoreCase(userRole);
    }

    private ResponseStatusException forbiddenAccess() {
        return new ResponseStatusException(
                HttpStatus.FORBIDDEN,
                "Accès au rendez-vous interdit");
    }

    private void validateBooking(
            Donneur donneur,
            Creneau creneau,
            Long rendezVousExcluId) {
        if (creneau.getDebut() == null
                || creneau.getFin() == null
                || creneau.getCapacite() == null) {
            throw new IllegalStateException("Créneau incomplet: " + creneau.getId());
        }

        LocalDateTime now = LocalDateTime.now();
        if (creneau.getDebut().isBefore(now) || !creneau.getFin().isAfter(now)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Le créneau n'est plus ouvert");
        }

        EligibilityResponse eligibility = eligibilityService.verifier(
                donneur,
                hasActiveDeferral(donneur.getId()));
        if (!eligibility.eligible()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    eligibility.motif());
        }

        long planifies = rendezVousRepository.countByCreneauIdAndStatut(
                creneau.getId(),
                "PLANIFIE");
        if (planifies >= creneau.getCapacite()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Créneau complet");
        }

        LocalDate dateCible = creneau.getDebut().toLocalDate();
        boolean dejaReserve = rendezVousRepository
                .findByDonneurIdAndStatut(donneur.getId(), "PLANIFIE")
                .stream()
                .filter(rendezVous -> rendezVousExcluId == null
                        || !Objects.equals(rendezVous.getId(), rendezVousExcluId))
                .anyMatch(rendezVous -> rendezVous.getCreneau() != null
                        && rendezVous.getCreneau().getDebut() != null
                        && dateCible.equals(rendezVous.getCreneau().getDebut().toLocalDate()));
        if (dejaReserve) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Un rendez-vous existe déjà ce jour");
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

        Donneur donneur = rendezVous.getDonneur();
        Centre centre = rendezVous.getCentre();
        Creneau creneau = rendezVous.getCreneau();

        return new RendezVousResponse(

                rendezVous.getId(),

                donneur == null ? null : donneur.getId(),

                centre == null ? null : centre.getId(),

                creneau == null ? null : creneau.getId(),

                rendezVous.getCanal(),

                rendezVous.getStatut(),

                donneur == null
                        ? null
                        : (donneur.getPrenom() + " " + donneur.getNom()).trim(),

                centre == null ? null : centre.getNom(),

                creneau == null ? null : creneau.getDebut(),

                creneau == null ? null : creneau.getFin());
    }
}
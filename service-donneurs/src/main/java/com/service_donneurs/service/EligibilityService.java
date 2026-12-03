package com.service_donneurs.service;

import com.service_donneurs.config.BloodRulesProperties;
import com.service_donneurs.dto.EligibilityControl;
import com.service_donneurs.dto.EligibilityResponse;
import com.service_donneurs.model.Ajournement;
import com.service_donneurs.model.Donneur;
import com.service_donneurs.repository.AjournementRepository;
import com.service_donneurs.repository.DonneurRepository;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.Period;
import java.util.List;
import java.util.Optional;

@Service
public class EligibilityService {

    private final DonneurRepository donneurRepository;
    private final AjournementRepository ajournementRepository;
    private final BloodRulesProperties rules;

    public EligibilityService(
            DonneurRepository donneurRepository,
            AjournementRepository ajournementRepository,
            BloodRulesProperties rules) {
        this.donneurRepository = donneurRepository;
        this.ajournementRepository = ajournementRepository;
        this.rules = rules;
    }

    /**
     * Full check with the deferral detail (R4). Used by the eligibility endpoint
     * and the historical CIN alias.
     */
    public EligibilityResponse verifier(Donneur donneur) {
        Ajournement actif = trouverAjournementActif(donneur.getId()).orElse(null);
        return construire(donneur, actif);
    }

    /**
     * Historical shape used by booking and the visit start: the caller already
     * resolved whether a deferral is active.
     */
    public EligibilityResponse verifier(Donneur donneur, boolean ajournementActif) {
        return construireAvecAjournement(donneur, ajournementActif, null, null);
    }

    public EligibilityResponse verifierParDonneurId(Long donneurId) {
        Donneur donneur = donneurRepository.findById(donneurId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Donneur introuvable"));
        return verifier(donneur);
    }

    public EligibilityResponse verifierParCin(String cin) {
        Donneur donneur = donneurRepository.findByCin(cin)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Donneur introuvable"));
        return verifier(donneur);
    }

    private Optional<Ajournement> trouverAjournementActif(Long donneurId) {
        if (donneurId == null) {
            return Optional.empty();
        }
        LocalDate today = LocalDate.now();
        return ajournementRepository.findByDonneurId(donneurId).stream()
                .filter(a -> a.getDateDebut() != null
                        && a.getDateFin() != null
                        && !a.getDateDebut().isAfter(today)
                        && !a.getDateFin().isBefore(today))
                .findFirst();
    }

    private EligibilityResponse construire(Donneur donneur, Ajournement actif) {
        return construireAvecAjournement(
                donneur,
                actif != null,
                actif == null ? null : actif.getMotif(),
                actif == null ? null : actif.getDateFin());
    }

    private EligibilityResponse construireAvecAjournement(
            Donneur donneur,
            boolean ajournementActif,
            String motifAjournement,
            LocalDate dateFinAjournement) {

        int age = Period.between(donneur.getDateNaissance(), LocalDate.now()).getYears();
        boolean premierDon = Boolean.TRUE.equals(donneur.getPremierDon());
        int poids = donneur.getPoidsKg() == null ? 0 : donneur.getPoidsKg();

        boolean r1 = age >= rules.getAgeMin() && age <= rules.getAgeMax();
        boolean r2 = !(premierDon && age > rules.getAgePremierDonMax());
        boolean r3 = poids >= rules.getPoidsMinKg();
        boolean r4 = !ajournementActif;

        List<EligibilityControl> controles = List.of(
                new EligibilityControl(
                        "R1_AGE",
                        r1,
                        String.valueOf(age),
                        rules.getAgeMin() + "-" + rules.getAgeMax()),
                new EligibilityControl(
                        "R2_PREMIER_DON_APRES_65",
                        r2,
                        premierDon ? String.valueOf(age) : "PREMIER_DON_EFFECTUE",
                        String.valueOf(rules.getAgePremierDonMax())),
                new EligibilityControl(
                        "R3_POIDS",
                        r3,
                        String.valueOf(poids),
                        String.valueOf(rules.getPoidsMinKg())),
                new EligibilityControl(
                        "R4_AJOURNEMENT",
                        r4,
                        ajournementActif ? motifAjournement : "AUCUN",
                        null));

        String motif;
        if (!r1) {
            motif = age < rules.getAgeMin() ? "AGE_MIN_NON_ATTEINT" : "AGE_MAX_DEPASSE";
        } else if (!r2) {
            motif = "PREMIER_DON_APRES_65";
        } else if (!r3) {
            motif = "POIDS_INSUFFISANT";
        } else if (!r4) {
            motif = "AJOURNEMENT_ACTIF";
        } else {
            motif = "ELIGIBLE";
        }

        boolean eligible = "ELIGIBLE".equals(motif);
        String statut = eligible
                ? "ELIGIBLE"
                : ("AJOURNEMENT_ACTIF".equals(motif)
                        ? "AJOURNE_TEMPORAIREMENT"
                        : "NON_ELIGIBLE");

        return new EligibilityResponse(
                eligible,
                statut,
                motif,
                "AJOURNE_TEMPORAIREMENT".equals(statut) ? dateFinAjournement : null,
                controles);
    }
}

package com.service_donneurs.service;

import com.service_donneurs.dto.CreneauRequest;
import com.service_donneurs.dto.CreneauResponse;
import com.service_donneurs.config.BloodRulesProperties;
import com.service_donneurs.model.Centre;
import com.service_donneurs.model.Creneau;
import com.service_donneurs.repository.CentreRepository;
import com.service_donneurs.repository.CreneauRepository;
import com.service_donneurs.repository.RendezVousRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class CreneauService {

    private final CreneauRepository creneauRepository;
    private final CentreRepository centreRepository;
    private final RendezVousRepository rendezVousRepository;
    private final BloodRulesProperties rules;

    public CreneauService(
            CreneauRepository creneauRepository,
            CentreRepository centreRepository,
            RendezVousRepository rendezVousRepository,
            BloodRulesProperties rules) {
        this.creneauRepository = creneauRepository;
        this.centreRepository = centreRepository;
        this.rendezVousRepository = rendezVousRepository;
        this.rules = rules;
    }

    public List<CreneauResponse> getAll() {
        return creneauRepository.findAll().stream()
                .map(this::toResponse)
                .toList();
    }

    public List<CreneauResponse> getByCentre(Long centreId) {
        return creneauRepository.findByCentreId(centreId).stream()
                .map(this::toResponse)
                .toList();
    }

    public List<CreneauResponse> getOpenByCentreAndDate(Long centreId, LocalDate date) {
        if (!centreRepository.existsById(centreId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Centre introuvable");
        }

        LocalDateTime now = LocalDateTime.now();
        LocalDateTime dateStart = date.atStartOfDay();
        LocalDateTime start = dateStart.isAfter(now) ? dateStart : now;
        LocalDateTime end = date.plusDays(1).atStartOfDay();

        return creneauRepository
                .findByCentreIdAndDebutGreaterThanEqualAndDebutLessThanAndFinAfterOrderByDebutAsc(
                        centreId, start, end, now)
                .stream()
                .map(this::toResponse)
                .filter(creneau -> creneau.placesRestantes() > 0)
                .toList();
    }

    public CreneauResponse create(CreneauRequest request) {
        Centre centre = centreRepository.findById(request.centreId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Centre introuvable"));

        Creneau creneau = new Creneau();
        creneau.setCentre(centre);
        creneau.setDebut(request.debut());
        creneau.setFin(request.fin());
        creneau.setCapacite(
                request.capacite() != null
                        ? request.capacite()
                        : rules.getCreneauCapaciteDefaut());

        return toResponse(creneauRepository.save(creneau));
    }

    public void delete(Long id) {
        creneauRepository.deleteById(id);
    }

    private CreneauResponse toResponse(Creneau creneau) {
        long placesReservees = rendezVousRepository
                .countByCreneauIdAndStatut(creneau.getId(), "PLANIFIE");
        int placesRestantes = (int) Math.max(0L, (long) creneau.getCapacite() - placesReservees);
        return new CreneauResponse(
                creneau.getId(),
                creneau.getCentre() == null ? null : creneau.getCentre().getId(),
                creneau.getDebut(),
                creneau.getFin(),
                creneau.getCapacite(),
                placesRestantes);
    }
}
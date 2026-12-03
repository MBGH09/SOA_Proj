package com.service_donneurs.service;

import com.service_donneurs.dto.CentreRequest;
import com.service_donneurs.dto.CentreResponse;
import com.service_donneurs.model.Centre;
import com.service_donneurs.repository.CentreRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
public class CentreService {

    private final CentreRepository centreRepository;

    public CentreService(CentreRepository centreRepository) {
        this.centreRepository = centreRepository;
    }

    public List<CentreResponse> getAll() {
        return getAll(null, null);
    }

    public List<CentreResponse> getAll(String type, String ville) {
        return centreRepository.findAll().stream()
                .filter(centre -> type == null || type.isBlank()
                        || type.trim().equalsIgnoreCase(centre.getType()))
                .filter(centre -> ville == null || ville.isBlank()
                        || ville.trim().equalsIgnoreCase(centre.getVille()))
                .map(this::toResponse)
                .toList();
    }

    public CentreResponse getById(Long id) {
        return toResponse(requireCentre(id));
    }

    public CentreResponse create(CentreRequest request) {
        Centre centre = toEntity(request);
        return toResponse(centreRepository.save(centre));
    }

    public CentreResponse update(Long id, CentreRequest request) {

        Centre existing = requireCentre(id);

        existing.setNom(request.nom());
        existing.setType(request.type());
        existing.setVille(request.ville());
        existing.setDateDebut(request.dateDebut());
        existing.setDateFin(request.dateFin());

        return toResponse(centreRepository.save(existing));
    }

    public void delete(Long id) {
        centreRepository.delete(requireCentre(id));
    }

    private Centre requireCentre(Long id) {
        return centreRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Centre introuvable"));
    }

    private Centre toEntity(CentreRequest request) {
        Centre centre = new Centre();
        centre.setNom(request.nom());
        centre.setType(request.type());
        centre.setVille(request.ville());
        centre.setDateDebut(request.dateDebut());
        centre.setDateFin(request.dateFin());
        return centre;
    }

    private CentreResponse toResponse(Centre centre) {
        return new CentreResponse(
                centre.getId(),
                centre.getNom(),
                centre.getType(),
                centre.getVille(),
                centre.getDateDebut(),
                centre.getDateFin());
    }
}
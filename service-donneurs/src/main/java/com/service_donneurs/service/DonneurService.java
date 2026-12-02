package com.service_donneurs.service;

import com.service_donneurs.dto.DonneurRequest;
import com.service_donneurs.dto.DonneurResponse;
import com.service_donneurs.config.DonorIdentityProperties;
import com.service_donneurs.model.Donneur;
import com.service_donneurs.repository.DonneurRepository;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;

@Service
public class DonneurService {

    private final DonneurRepository donneurRepository;
    private final DonorIdentityProperties donorIdentity;

    public DonneurService(
            DonneurRepository donneurRepository,
            DonorIdentityProperties donorIdentity) {
        this.donneurRepository = donneurRepository;
        this.donorIdentity = donorIdentity;
    }

    public List<DonneurResponse> getAll() {
        return donneurRepository.findAll().stream()
                .map(this::toResponse)
                .toList();
    }

    public DonneurResponse getById(Long id) {
        return toResponse(donneurRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Donneur introuvable")));
    }

    public DonneurResponse create(DonneurRequest request) {

        if (request == null
                || request.cin() == null
                || !request.cin().matches("\\d{8}")
                || request.nom() == null
                || request.nom().isBlank()
                || request.prenom() == null
                || request.prenom().isBlank()
                || request.dateNaissance() == null
                || request.poidsKg() == null
                || request.groupeSanguin() == null
                || request.groupeSanguin().isBlank()) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Donneur invalide");
        }
        if (donneurRepository.findByCin(request.cin()).isPresent()) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "CIN déjà existant");
        }

        Donneur donneur = new Donneur();

        donneur.setCin(request.cin());
        donneur.setNom(request.nom());
        donneur.setPrenom(request.prenom());
        donneur.setDateNaissance(request.dateNaissance());
        donneur.setPoidsKg(request.poidsKg());
        donneur.setGroupeSanguin(request.groupeSanguin());
        donneur.setVille(request.ville());
        donneur.setTelephone(request.telephone());
        donneur.setPremierDon(
                request.premierDon() == null
                        ? Boolean.TRUE
                        : request.premierDon());

        return toResponse(
                donneurRepository.save(donneur));
    }

    public DonneurResponse update(
            Long id,
            DonneurRequest request,
            String userId,
            String userRole) {

        Donneur donneur = donneurRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Donneur introuvable"));
        requireMutationAccess(donneur.getId(), userId, userRole);

        donneur.setNom(request.nom());
        donneur.setPrenom(request.prenom());
        donneur.setPoidsKg(request.poidsKg());
        donneur.setVille(request.ville());
        donneur.setTelephone(request.telephone());
        donneur.setDateNaissance(
                request.dateNaissance());

        donneur.setGroupeSanguin(
                request.groupeSanguin());

        if (request.premierDon() != null) {
            donneur.setPremierDon(request.premierDon());
        }

        return toResponse(donneurRepository.save(donneur));
    }

    public void delete(Long id, String userId, String userRole) {
        Donneur donneur = donneurRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Donneur introuvable"));
        requireMutationAccess(donneur.getId(), userId, userRole);
        donneurRepository.delete(donneur);
    }

    private void requireMutationAccess(Long donneurId, String userId, String userRole) {
        boolean staff = "STAFF_CENTRE".equalsIgnoreCase(userRole)
                || "ADMIN".equalsIgnoreCase(userRole);
        boolean owner = "DONOR".equalsIgnoreCase(userRole)
                && donorIdentity.matchesDonor(userId, donneurId);
        if (!staff && !owner) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Modification du donneur interdite");
        }
    }

    private DonneurResponse toResponse(Donneur donneur) {
        return new DonneurResponse(
                donneur.getId(),
                donneur.getCin(),
                donneur.getNom(),
                donneur.getPrenom(),
                donneur.getDateNaissance(),
                donneur.getPoidsKg(),
                donneur.getGroupeSanguin(),
                donneur.getVille(),
                donneur.getTelephone(),
                donneur.getPremierDon());
    }

}
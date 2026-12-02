package com.service_donneurs.service;

import com.service_donneurs.config.DonorIdentityProperties;
import com.service_donneurs.dto.AjournementRequest;
import com.service_donneurs.dto.AjournementResponse;
import com.service_donneurs.model.Ajournement;
import com.service_donneurs.model.Donneur;
import com.service_donneurs.repository.AjournementRepository;
import com.service_donneurs.repository.DonneurRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
public class AjournementService {

    private final AjournementRepository ajournementRepository;
    private final DonneurRepository donneurRepository;
    private final DonorIdentityProperties donorIdentity;

    public AjournementService(
            AjournementRepository ajournementRepository,
            DonneurRepository donneurRepository,
            DonorIdentityProperties donorIdentity) {

        this.ajournementRepository = ajournementRepository;
        this.donneurRepository = donneurRepository;
        this.donorIdentity = donorIdentity;
    }

    public List<AjournementResponse> getByDonneur(
            Long donneurId,
            String userId,
            String userRole) {
        requireDonorAccess(donneurId, userId, userRole);

        return ajournementRepository
                .findByDonneurId(donneurId).stream()
                .map(this::toResponse)
                .toList();
    }

    public AjournementResponse create(
            Long donneurId,
            AjournementRequest request,
            String userRole) {
        requireStaff(userRole);
        if (request == null
                || (request.donneurId() != null && !request.donneurId().equals(donneurId))) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Le donneur du corps ne correspond pas au donneur du chemin");
        }

        Donneur donneur = donneurRepository.findById(donneurId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Donneur introuvable"));

        if (request.dateFin() != null
                && request.dateDebut() != null
                && request.dateFin().isBefore(request.dateDebut())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "La date de fin doit être postérieure ou égale à la date de début");
        }

        Ajournement ajournement = new Ajournement();
        ajournement.setDonneur(donneur);
        ajournement.setMotif(request.motif());
        ajournement.setDateDebut(request.dateDebut());
        ajournement.setDateFin(request.dateFin());

        return toResponse(ajournementRepository.save(ajournement));
    }

    public void delete(Long donneurId, Long ajournementId, String userRole) {
        requireStaff(userRole);
        Ajournement ajournement = ajournementRepository.findById(ajournementId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Ajournement introuvable"));
        if (ajournement.getDonneur() == null
                || !donneurId.equals(ajournement.getDonneur().getId())) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND, "Ajournement introuvable");
        }
        ajournementRepository.delete(ajournement);
    }

    private void requireDonorAccess(Long donneurId, String userId, String userRole) {
        boolean staff = isStaff(userRole);
        boolean owner = "DONOR".equalsIgnoreCase(userRole)
                && donorIdentity.matchesDonor(userId, donneurId);
        if (!staff && !owner) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Accès aux ajournements interdit");
        }
    }

    private void requireStaff(String userRole) {
        if (!isStaff(userRole)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Opération réservée au personnel du centre");
        }
    }

    private boolean isStaff(String userRole) {
        return "STAFF_CENTRE".equalsIgnoreCase(userRole)
                || "ADMIN".equalsIgnoreCase(userRole);
    }

    private AjournementResponse toResponse(Ajournement ajournement) {
        return new AjournementResponse(
                ajournement.getId(),
                ajournement.getDonneur() == null ? null : ajournement.getDonneur().getId(),
                ajournement.getMotif(),
                ajournement.getDateDebut(),
                ajournement.getDateFin());
    }
}
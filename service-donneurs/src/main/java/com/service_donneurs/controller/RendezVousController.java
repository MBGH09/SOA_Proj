package com.service_donneurs.controller;

import com.service_donneurs.dto.RendezVousRequest;
import com.service_donneurs.dto.RendezVousMoveRequest;
import com.service_donneurs.dto.RendezVousResponse;
import com.service_donneurs.service.RendezVousService;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpStatus;
import java.util.List;

@RestController
@RequestMapping("/api/v1/rendez-vous")
public class RendezVousController {

    private final RendezVousService rendezVousService;

    public RendezVousController(
            RendezVousService rendezVousService) {

        this.rendezVousService = rendezVousService;
    }

    @GetMapping
    public List<RendezVousResponse> getAll(
            @RequestParam(name = "donneurId", required = false) Long donneurId,
            @RequestParam(name = "centreId", required = false) Long centreId,
            @RequestParam(name = "date", required = false) java.time.LocalDate date,
            @RequestParam(name = "statut", required = false) String statut,
            @RequestHeader(name = "X-User-Id", required = false) String userId,
            @RequestHeader(name = "X-User-Role", required = false) String userRole) {

        return rendezVousService.search(
                userId, userRole, donneurId, centreId, date, statut);
    }

    @GetMapping("/{id}")
    public RendezVousResponse getById(
            @PathVariable Long id,
            @RequestHeader(name = "X-User-Id", required = false) String userId,
            @RequestHeader(name = "X-User-Role", required = false) String userRole) {

        return rendezVousService.getById(id, userId, userRole);
    }

    @GetMapping("/donneur/{id}")
    public List<RendezVousResponse> getByDonneur(
            @PathVariable Long id,
            @RequestHeader(name = "X-User-Id", required = false) String userId,
            @RequestHeader(name = "X-User-Role", required = false) String userRole) {

        return rendezVousService.getByDonneur(id, userId, userRole);
    }

  @PostMapping
@ResponseStatus(HttpStatus.CREATED)
public RendezVousResponse create(
        @RequestBody RendezVousRequest request,
        @RequestHeader(name = "X-User-Id", required = false) String userId,
        @RequestHeader(name = "X-User-Role", required = false) String userRole) {

    return rendezVousService.create(request, userId, userRole);
}

    @PatchMapping("/{id}")
    public RendezVousResponse deplacer(
            @PathVariable Long id,
            @RequestBody RendezVousMoveRequest request,
            @RequestHeader(name = "X-User-Id", required = false) String userId,
            @RequestHeader(name = "X-User-Role", required = false) String userRole) {
        return rendezVousService.deplacer(id, request, userId, userRole);
    }

    @PutMapping("/{id}/annuler")
    public RendezVousResponse annuler(
            @PathVariable Long id,
            @RequestHeader(name = "X-User-Id", required = false) String userId,
            @RequestHeader(name = "X-User-Role", required = false) String userRole) {

        return rendezVousService.annuler(id, userId, userRole);
    }

    @PostMapping("/{id}/absence")
    public RendezVousResponse marquerAbsent(
            @PathVariable Long id,
            @RequestHeader(name = "X-User-Role", required = false) String userRole) {

        return rendezVousService.marquerAbsent(id, userRole);
    }

    @DeleteMapping("/{id}")
    public void delete(
            @PathVariable Long id,
            @RequestHeader(name = "X-User-Id", required = false) String userId,
            @RequestHeader(name = "X-User-Role", required = false) String userRole) {

        rendezVousService.delete(id, userId, userRole);
    }
    
}
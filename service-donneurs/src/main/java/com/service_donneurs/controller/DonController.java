package com.service_donneurs.controller;

import com.service_donneurs.dto.DonResponse;
import com.service_donneurs.dto.DonStartRequest;
import com.service_donneurs.dto.EtapeDonResponse;
import com.service_donneurs.dto.EntretienRequest;
import com.service_donneurs.dto.PrelevementRequest;
import com.service_donneurs.dto.ReceptionRequest;
import com.service_donneurs.dto.ReposRequest;
import com.service_donneurs.service.DonService;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/dons")
public class DonController {

    private final DonService donService;

    public DonController(DonService donService) {
        this.donService = donService;
    }

    @GetMapping
    public List<DonResponse> getAll(
            @RequestParam(name = "donneurId", required = false) Long donneurId,
            @RequestParam(name = "centreId", required = false) Long centreId,
            @RequestParam(name = "date", required = false) LocalDate date,
            @RequestParam(name = "etape", required = false) String etape,
            @RequestHeader(name = "X-User-Id", required = false) String userId,
            @RequestHeader(name = "X-User-Role", required = false) String userRole) {

        return donService.search(
                donneurId, centreId, date, etape, userId, userRole);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public DonResponse startDon(
            @RequestBody DonStartRequest request) {

        return donService.toResponse(donService.startDon(request));
    }

    @GetMapping("/{id}")
    public DonResponse getDon(
            @PathVariable Long id) {

        return donService.getDonResponse(id);
    }

    @GetMapping("/{id}/etapes")
    public List<EtapeDonResponse> getEtapes(
            @PathVariable Long id,
            @RequestHeader(name = "X-User-Role", required = false) String userRole) {
        return donService.getEtapes(id, userRole);
    }

    @PostMapping("/{id}/reception")
    @ResponseStatus(HttpStatus.CREATED)
    public DonResponse reception(
            @PathVariable Long id,
            @RequestBody ReceptionRequest request) {

        return donService.toResponse(donService.reception(id, request));
    }

    @PostMapping("/{id}/entretien")
    @ResponseStatus(HttpStatus.CREATED)
    public DonResponse entretien(
            @PathVariable Long id,
            @RequestBody EntretienRequest request) {

        return donService.toResponse(donService.entretien(id, request));
    }

    @PostMapping("/{id}/prelevement")
    @ResponseStatus(HttpStatus.CREATED)
    public DonResponse prelevement(
            @PathVariable Long id,
            @RequestBody PrelevementRequest request) {

        return donService.toResponse(donService.prelevement(id, request));
    }

    @PostMapping("/{id}/repos")
    @ResponseStatus(HttpStatus.CREATED)
    public DonResponse repos(
            @PathVariable Long id,
            @RequestBody ReposRequest request) {

        return donService.toResponse(donService.repos(id, request));
    }
}

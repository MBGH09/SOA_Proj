package com.service_donneurs.controller;

import com.service_donneurs.dto.DonStartRequest;
import com.service_donneurs.dto.EtapeDonResponse;
import com.service_donneurs.dto.EntretienRequest;
import com.service_donneurs.dto.PrelevementRequest;
import com.service_donneurs.dto.ReposRequest;
import com.service_donneurs.model.Don;
import com.service_donneurs.service.DonService;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/dons")
public class DonController {

    private final DonService donService;

    public DonController(DonService donService) {
        this.donService = donService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Don startDon(
            @RequestBody DonStartRequest request) {

        return donService.startDon(request);
    }

    @GetMapping("/{id}")
    public Don getDon(
            @PathVariable Long id) {

        return donService.getDon(id);
    }

    @GetMapping("/{id}/etapes")
    public List<EtapeDonResponse> getEtapes(
            @PathVariable Long id,
            @RequestHeader(name = "X-User-Role", required = false) String userRole) {
        return donService.getEtapes(id, userRole);
    }

    @PostMapping("/{id}/entretien")
    @ResponseStatus(HttpStatus.CREATED)
    public Don entretien(
            @PathVariable Long id,
            @RequestBody EntretienRequest request) {

        return donService.entretien(id, request);
    }

    @PostMapping("/{id}/prelevement")
    @ResponseStatus(HttpStatus.CREATED)
    public Don prelevement(
            @PathVariable Long id,
            @RequestBody PrelevementRequest request) {

        return donService.prelevement(id, request);
    }

    @PostMapping("/{id}/repos")
    @ResponseStatus(HttpStatus.CREATED)
    public Don repos(
            @PathVariable Long id,
            @RequestBody ReposRequest request) {

        return donService.repos(id, request);
    }
}
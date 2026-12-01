package com.service_donneurs.controller;

import com.service_donneurs.dto.CreneauRequest;
import com.service_donneurs.dto.CreneauResponse;
import com.service_donneurs.service.CreneauService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
public class CreneauController {

    private final CreneauService creneauService;

    public CreneauController(CreneauService creneauService) {
        this.creneauService = creneauService;
    }

    @GetMapping({"/api/v1/creneaux", "/api/creneaux"})
    public List<CreneauResponse> getAll() {
        return creneauService.getAll();
    }

    @GetMapping("/api/v1/centres/{id}/creneaux")
    public List<CreneauResponse> getOpenByCentre(
            @PathVariable Long id,
            @RequestParam LocalDate date) {

        return creneauService.getOpenByCentreAndDate(id, date);
    }

    @GetMapping("/api/centres/{id}/creneaux")
    public List<CreneauResponse> getByCentre(@PathVariable Long id) {
        return creneauService.getByCentre(id);
    }

    @PostMapping({"/api/v1/creneaux", "/api/creneaux"})
    @ResponseStatus(HttpStatus.CREATED)
    public CreneauResponse create(
            @RequestBody CreneauRequest request) {

        return creneauService.create(request);
    }

    @PostMapping("/api/v1/centres/{id}/creneaux")
    @ResponseStatus(HttpStatus.CREATED)
    public CreneauResponse createForCentre(
            @PathVariable Long id,
            @RequestBody CreneauRequest request) {

        return creneauService.create(new CreneauRequest(
                id,
                request.debut(),
                request.fin(),
                request.capacite()));
    }

    @DeleteMapping({"/api/v1/creneaux/{id}", "/api/creneaux/{id}"})
    public void delete(
            @PathVariable Long id) {

        creneauService.delete(id);
    }
}
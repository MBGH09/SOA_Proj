package com.service_donneurs.controller;

import com.service_donneurs.dto.CentreRequest;
import com.service_donneurs.dto.CentreResponse;
import com.service_donneurs.service.CentreService;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping({"/api/v1/centres", "/api/centres"})
public class CentreController {

    private final CentreService centreService;

    public CentreController(CentreService centreService) {
        this.centreService = centreService;
    }

    @GetMapping
    public List<CentreResponse> getAll(
            @RequestParam(name = "type", required = false) String type,
            @RequestParam(name = "ville", required = false) String ville) {
        return centreService.getAll(type, ville);
    }

    @GetMapping("/{id}")
    public CentreResponse getById(@PathVariable Long id) {
        return centreService.getById(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CentreResponse create(
            @RequestBody CentreRequest request,
            @RequestHeader(name = "X-User-Role", required = false) String userRole) {
        requireStaffOrAdmin(userRole);
        return centreService.create(request);
    }

    @PutMapping("/{id}")
    public CentreResponse update(
            @PathVariable Long id,
            @RequestBody CentreRequest request,
            @RequestHeader(name = "X-User-Role", required = false) String userRole) {
        requireStaffOrAdmin(userRole);
        return centreService.update(id, request);
    }

    @DeleteMapping("/{id}")
    public void delete(
            @PathVariable Long id,
            @RequestHeader(name = "X-User-Role", required = false) String userRole) {
        requireStaffOrAdmin(userRole);
        centreService.delete(id);
    }

    private static void requireStaffOrAdmin(String userRole) {
        if (!"STAFF_CENTRE".equalsIgnoreCase(userRole)
                && !"ADMIN".equalsIgnoreCase(userRole)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Modification du centre interdite");
        }
    }
}
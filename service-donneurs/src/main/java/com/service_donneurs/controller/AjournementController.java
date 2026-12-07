package com.service_donneurs.controller;

import com.service_donneurs.dto.AjournementRequest;
import com.service_donneurs.dto.AjournementResponse;
import com.service_donneurs.service.AjournementService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/donneurs/{donneurId}/ajournements")
public class AjournementController {

    private final AjournementService ajournementService;

    public AjournementController(
            AjournementService ajournementService) {

        this.ajournementService = ajournementService;
    }

    @GetMapping
    public List<AjournementResponse> getByDonneur(
            @PathVariable Long donneurId,
            @RequestHeader(name = "X-User-Id", required = false) String userId,
            @RequestHeader(name = "X-User-Role", required = false) String userRole) {

        return ajournementService
                .getByDonneur(donneurId, userId, userRole);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AjournementResponse create(
            @PathVariable Long donneurId,
            @RequestBody AjournementRequest request,
            @RequestHeader(name = "X-User-Role", required = false) String userRole) {

        return ajournementService
                .create(donneurId, request, userRole);
    }

    @DeleteMapping("/{ajournementId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @PathVariable Long donneurId,
            @PathVariable Long ajournementId,
            @RequestHeader(name = "X-User-Role", required = false) String userRole) {

        ajournementService.delete(donneurId, ajournementId, userRole);
    }
}
package com.service_donneurs.controller;

import com.service_donneurs.dto.DonneurAuthentificationRequest;
import com.service_donneurs.dto.DonneurAuthentificationResponse;
import com.service_donneurs.dto.DonneurPage;
import com.service_donneurs.dto.DonneurRequest;
import com.service_donneurs.dto.DonneurResponse;
import com.service_donneurs.service.DonneurService;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.bind.annotation.ResponseStatus;

import java.util.List;

@RestController
@RequestMapping({"/api/v1/donneurs", "/api/donneurs"})
public class DonneurController {

    private final DonneurService donneurService;

    public DonneurController(DonneurService donneurService) {
        this.donneurService = donneurService;
    }

    @GetMapping
    public List<DonneurResponse> getAll(
            @RequestParam(name = "groupe", required = false) String groupe,
            @RequestParam(name = "ville", required = false) String ville,
            @RequestParam(name = "cin", required = false) String cin,
            @RequestParam(name = "page", required = false, defaultValue = "0") int page,
            @RequestParam(name = "size", required = false, defaultValue = "20") int size,
            @RequestHeader(name = "X-User-Id", required = false) String userId,
            @RequestHeader(name = "X-User-Role", required = false) String userRole,
            HttpServletResponse response) {

        DonneurPage result = donneurService.search(
                userId, userRole, groupe, ville, cin, page, size);
        response.setHeader("X-Total-Count", Long.toString(result.total()));
        return result.content();
    }

    @GetMapping("/{id}")
    public DonneurResponse getById(
            @PathVariable Long id,
            @RequestHeader(name = "X-User-Id", required = false) String userId,
            @RequestHeader(name = "X-User-Role", required = false) String userRole) {
        return donneurService.getById(id, userId, userRole);
    }

 @PostMapping
@ResponseStatus(HttpStatus.CREATED)
public DonneurResponse create(
        @RequestBody DonneurRequest request) {

    return donneurService.create(request);
}

    /**
     * Connexion d'un donneur (usage interne, appelé par le Gateway). Le CIN tient
     * lieu de nom d'utilisateur et le mot de passe est vérifié ici, dans le
     * service qui possède le hachage. Répond 401 sur CIN inconnu ou mot de passe
     * incorrect.
     */
    @PostMapping("/authentification")
    public DonneurAuthentificationResponse authentifier(
            @RequestBody DonneurAuthentificationRequest request) {

        return donneurService.authentifier(request.cin(), request.motDePasse());
    }

    @PutMapping("/{id}")
    public DonneurResponse update(
            @PathVariable Long id,
            @RequestBody DonneurRequest request,
            @RequestHeader(name = "X-User-Id", required = false) String userId,
            @RequestHeader(name = "X-User-Role", required = false) String userRole) {

        return donneurService.update(id, request, userId, userRole);
    }

    @DeleteMapping("/{id}")
    public void delete(
            @PathVariable Long id,
            @RequestHeader(name = "X-User-Id", required = false) String userId,
            @RequestHeader(name = "X-User-Role", required = false) String userRole) {

        donneurService.delete(id, userId, userRole);
    }

  
}

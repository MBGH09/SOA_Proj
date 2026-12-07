package com.service_demandes.controller;

import com.service_demandes.dto.SeuilsRequest;
import com.service_demandes.service.StockBridge;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * A1 — écriture des seuils d'alerte d'un lieu.
 *
 * <p>Réservé aux administrateurs par le Gateway. Le pont transmet la mise à jour
 * à service-don-stock ({@code MettreAJourSeuils}) et renvoie les niveaux
 * recalculés du lieu.</p>
 */
@RestController
@RequestMapping("/api/v1/stock/lieux")
public class StockSeuilsController {

    private final StockBridge bridge;

    public StockSeuilsController(StockBridge bridge) {
        this.bridge = bridge;
    }

    @PutMapping(value = "/{lieuId}/seuils",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public List<Map<String, Object>> mettreAJourSeuils(
            @PathVariable String lieuId,
            @Valid @RequestBody SeuilsRequest request) {

        return bridge.mettreAJourSeuils(lieuId, request.seuils());
    }
}

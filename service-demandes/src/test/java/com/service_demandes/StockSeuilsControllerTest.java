package com.service_demandes;

import com.service_demandes.service.StockBridge;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * R10 : le groupe sanguin et le composant d'un seuil d'alerte sont des enums
 * du contrat. Une valeur inconnue doit etre refusee en 400 avant tout appel
 * au stock, et non transmise telle quelle a service-don-stock.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class StockSeuilsControllerTest {

    private static final String URL = "/api/v1/stock/lieux/lieu-crts-sfax/seuils";

    @Autowired
    MockMvc mvc;
    @MockitoBean
    StockBridge bridge;

    private static String corps(String groupe, String composant) {
        return """
                {
                  "seuils": [
                    {"groupeSanguin": "%s", "composant": "%s", "seuilAlerte": 5}
                  ]
                }
                """.formatted(groupe, composant);
    }

    @Test
    void groupeSanguinInconnu_400_et_aucun_appel_au_stock() throws Exception {
        mvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON)
                        .content(corps("XX", "CGR")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        verifyNoInteractions(bridge);
    }

    @Test
    void composantInconnu_400_et_aucun_appel_au_stock() throws Exception {
        mvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON)
                        .content(corps("O_NEG", "PLASMETTES")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        verifyNoInteractions(bridge);
    }

    @Test
    void seuilsValides_transmis_au_stock() throws Exception {
        when(bridge.mettreAJourSeuils(eq("lieu-crts-sfax"), anyList()))
                .thenReturn(List.of(Map.of("lieuId", "lieu-crts-sfax")));

        mvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON)
                        .content(corps("O_NEG", "CGR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].lieuId").value("lieu-crts-sfax"));
    }
}

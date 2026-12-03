package com.service_demandes.support;

import com.service_demandes.service.StockBridge;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * In-test stock bridge. Defaults to disconnected so ReconciliationJob does not
 * auto-close public appeals. Tests that need closure call {@link #simulerStockSuffisant()}.
 */
@Component
@Primary
@Profile("test")
public class StockBridgeTestStub implements StockBridge {

    private final AtomicBoolean connecte = new AtomicBoolean(false);
    private final AtomicReference<String> niveauStock = new AtomicReference<>("BAS");

    public void reinitialiser() {
        connecte.set(false);
        niveauStock.set("BAS");
    }

    public void simulerStockSuffisant() {
        connecte.set(true);
        niveauStock.set("MOYEN");
    }

    @Override
    public SseEmitter souscrire(String lieuId, String groupeSanguin) {
        return new SseEmitter(0L);
    }

    @Override
    public List<Map<String, Object>> obtenirNiveaux(String lieuId, String groupeSanguin) {
        if (!connecte.get()) {
            return List.of();
        }
        String groupe = groupeSanguin != null ? groupeSanguin : "O_NEG";
        Map<String, Object> niveau = new LinkedHashMap<>();
        niveau.put("lieuId", lieuId != null ? lieuId : "HOP-TEST");
        niveau.put("groupeSanguin", groupe);
        niveau.put("composant", "CGR");
        niveau.put("disponible", "MOYEN".equals(niveauStock.get()) || "HAUT".equals(niveauStock.get()) ? 10 : 0);
        niveau.put("niveau", niveauStock.get());
        niveau.put("timestamp", Instant.now().toString());
        return List.of(niveau);
    }

    @Override
    public boolean estConnecte() {
        return connecte.get();
    }
}

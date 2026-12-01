package com.service_demandes.service;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Version mock du pont stock, active en profil {@code mock}.
 * Envoie des niveaux fictifs qui changent toutes les 5 secondes pour
 * permettre de développer le frontend sans service-don-stock.
 */
@Service
@Profile("mock")
public class StockBridgeServiceMock implements StockBridge {

    private static final Logger log = LoggerFactory.getLogger(StockBridgeServiceMock.class);

    /** Enregistre les abonnés SSE avec leurs filtres pour broadcast sélectif. */
    private record EmitterEntry(SseEmitter emitter, String lieuId, String groupeSanguin) {}

    private final List<EmitterEntry> emitters = new ArrayList<>();
    private final AtomicInteger tick = new AtomicInteger(0);
    private final ScheduledExecutorService scheduler =
            Executors.newSingleThreadScheduledExecutor(r -> new Thread(r, "stock-mock-scheduler"));

    @PostConstruct
    void demarrer() {
        scheduler.scheduleAtFixedRate(this::envoyerMaj, 5, 5, TimeUnit.SECONDS);
    }

    public SseEmitter souscrire(String lieuId, String groupeSanguin) {
        SseEmitter emitter = new SseEmitter(0L);
        EmitterEntry entry = new EmitterEntry(emitter, lieuId, groupeSanguin);
        
        synchronized (emitters) {
            emitters.add(entry);
        }
        emitter.onCompletion(() -> retirer(emitter));
        emitter.onTimeout(() -> retirer(emitter));
        emitter.onError(e -> retirer(emitter));

        // Snapshot initial filtré selon les paramètres du subscriber
        List<Map<String, Object>> snapshot = obtenirNiveaux(lieuId, groupeSanguin);
        try {
            for (Map<String, Object> niveau : snapshot) {
                emitter.send(SseEmitter.event().name("niveau").data(niveau));
            }
        } catch (IOException e) {
            retirer(emitter);
        }
        return emitter;
    }

    public List<Map<String, Object>> obtenirNiveaux(String lieuId, String groupeSanguin) {
        // Liste complète mock
        List<Map<String, Object>> tous = List.of(
                niveauFactice("CHU-1",  "O_NEG",  "CGR",        2, "BAS"),
                niveauFactice("CHU-1",  "A_POS",  "CGR",       12, "MOYEN"),
                niveauFactice("CHU-1",  "B_POS",  "PLASMA",    20, "HAUT"),
                niveauFactice("CRTS-1", "O_POS",  "PLAQUETTES", 5, "MOYEN")
        );

        // Appliquer les filtres comme le fait la production
        return tous.stream()
                .filter(n -> lieuId == null || lieuId.isBlank() || lieuId.equals(n.get("lieuId")))
                .filter(n -> groupeSanguin == null || groupeSanguin.isBlank()
                        || groupeSanguin.equalsIgnoreCase((String) n.get("groupeSanguin")))
                .toList();
    }

    public boolean estConnecte() { return true; }

    private void envoyerMaj() {
        int t = tick.incrementAndGet();
        Map<String, Object> msg = niveauFactice("CHU-1", "O_NEG", "CGR", t % 10, t % 10 <= 2 ? "BAS" : "MOYEN");
        List<EmitterEntry> morts = new ArrayList<>();
        synchronized (emitters) {
            for (EmitterEntry entry : emitters) {
                // Appliquer les filtres de chaque subscriber avant d'envoyer
                String msgLieu = (String) msg.get("lieuId");
                String msgGroupe = (String) msg.get("groupeSanguin");
                
                if (entry.lieuId() != null && !entry.lieuId().isBlank() && !entry.lieuId().equals(msgLieu)) {
                    continue;
                }
                if (entry.groupeSanguin() != null && !entry.groupeSanguin().isBlank() 
                        && !entry.groupeSanguin().equalsIgnoreCase(msgGroupe)) {
                    continue;
                }
                
                try {
                    entry.emitter().send(SseEmitter.event().name("niveau").data(msg));
                } catch (IOException ex) {
                    morts.add(entry);
                }
            }
            emitters.removeAll(morts);
        }
    }

    private void retirer(SseEmitter e) {
        synchronized (emitters) { 
            emitters.removeIf(entry -> entry.emitter() == e);
        }
    }

    private Map<String, Object> niveauFactice(String lieu, String groupe, String composant,
                                               int quantite, String niveauStr) {
        // Estimation du seuil cohérente avec StockBridgeService
        int seuilEstime;
        switch (niveauStr) {
            case "BAS":
                seuilEstime = Math.max(quantite, 5);
                break;
            case "MOYEN":
                seuilEstime = Math.max(quantite / 2, 5);
                break;
            case "HAUT":
            default:
                seuilEstime = Math.max(quantite / 3, 5);
                break;
        }

        Map<String, Object> map = new LinkedHashMap<>();
        map.put("lieuId",        lieu);
        map.put("lieuNom",       "Mock " + lieu);
        map.put("groupeSanguin", groupe);
        map.put("composant",     composant);
        map.put("quantite",      quantite);
        map.put("seuilAlerte",   seuilEstime);
        map.put("niveau",        niveauStr);
        map.put("timestamp",     Instant.now().toString());
        return map;
    }
}

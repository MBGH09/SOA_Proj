package com.service_demandes.service;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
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
    /** Seuils saisis par l'admin pendant la démo, par clé lieu|groupe|composant. */
    private final Map<String, Integer> seuilsSurcharges = new java.util.concurrent.ConcurrentHashMap<>();
    private final ScheduledExecutorService scheduler =
            Executors.newSingleThreadScheduledExecutor(r -> new Thread(r, "stock-mock-scheduler"));

    @PostConstruct
    void demarrer() {
        scheduler.scheduleAtFixedRate(this::envoyerMaj, 5, 5, TimeUnit.SECONDS);
    }

    @PreDestroy
    void arreter() {
        log.info("Arrêt du scheduler mock stock");
        scheduler.shutdown();
        try {
            if (!scheduler.awaitTermination(2, TimeUnit.SECONDS)) {
                scheduler.shutdownNow();
            }
        } catch (InterruptedException e) {
            scheduler.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    public SseEmitter souscrire(String lieuId, String groupeSanguin) {
        // R10 : valider groupeSanguin dès l'entrée pour rejeter les valeurs inconnues avec 400
        if (groupeSanguin != null && !groupeSanguin.isBlank()) {
            try {
                com.service_demandes.entity.GroupeSanguin.valueOf(groupeSanguin.toUpperCase());
            } catch (IllegalArgumentException e) {
                throw new com.service_demandes.exception.RequeteInvalideException(
                        "Groupe sanguin inconnu : '" + groupeSanguin
                        + "'. Valeurs acceptées : A_POS, A_NEG, B_POS, B_NEG, AB_POS, AB_NEG, O_POS, O_NEG");
            }
        }

        SseEmitter emitter = new SseEmitter(0L);
        EmitterEntry entry = new EmitterEntry(emitter, lieuId, groupeSanguin);

        emitter.onCompletion(() -> retirer(emitter));
        emitter.onTimeout(() -> retirer(emitter));
        emitter.onError(e -> retirer(emitter));

        // Enregistrement + snapshot sous le même verrou pour garantir l'ordre
        synchronized (emitters) {
            emitters.add(entry);

            // Snapshot initial filtré selon les paramètres du subscriber
            List<Map<String, Object>> snapshot = obtenirNiveaux(lieuId, groupeSanguin);
            try {
                for (Map<String, Object> niveau : snapshot) {
                    emitter.send(SseEmitter.event().name("niveau").data(niveau));
                }
            } catch (IOException e) {
                emitters.remove(entry);
                log.debug("Échec d'envoi du snapshot SSE mock, client retiré");
            }
        }

        return emitter;
    }

    public List<Map<String, Object>> obtenirNiveaux(String lieuId, String groupeSanguin) {
        // R10 : valider groupeSanguin AVANT le filtrage
        if (groupeSanguin != null && !groupeSanguin.isBlank()) {
            try {
                com.service_demandes.entity.GroupeSanguin.valueOf(groupeSanguin.toUpperCase());
            } catch (IllegalArgumentException e) {
                throw new com.service_demandes.exception.RequeteInvalideException(
                        "Groupe sanguin inconnu : '" + groupeSanguin
                        + "'. Valeurs acceptées : A_POS, A_NEG, B_POS, B_NEG, AB_POS, AB_NEG, O_POS, O_NEG");
            }
        }

        List<Map<String, Object>> tous = donneesFactices();

        // Appliquer les filtres comme le fait la production
        return tous.stream()
                .filter(n -> lieuId == null || lieuId.isBlank() || lieuId.equals(n.get("lieuId")))
                .filter(n -> groupeSanguin == null || groupeSanguin.isBlank()
                        || groupeSanguin.equalsIgnoreCase((String) n.get("groupeSanguin")))
                .toList();
    }

    public boolean estConnecte() {
        return true;
    }

    @Override
    public List<Map<String, Object>> mettreAJourSeuils(
            String lieuId,
            List<com.service_demandes.dto.SeuilAlerteRequest> seuils) {

        List<Map<String, Object>> existants = obtenirNiveaux(lieuId, null);
        if (existants.isEmpty()) {
            throw new com.service_demandes.exception.RessourceIntrouvableException(
                    "Lieu inconnu : " + lieuId);
        }
        for (com.service_demandes.dto.SeuilAlerteRequest seuil : seuils) {
            String cle = lieuId + "|" + seuil.groupeSanguin().toUpperCase()
                    + "|" + seuil.composant().toUpperCase();
            seuilsSurcharges.put(cle, seuil.seuilAlerte());
        }
        List<Map<String, Object>> maj = obtenirNiveaux(lieuId, null);
        synchronized (emitters) {
            for (Map<String, Object> niveau : maj) {
                for (EmitterEntry entry : emitters) {
                    try {
                        entry.emitter().send(SseEmitter.event().name("niveau").data(niveau));
                    } catch (IOException ignored) {
                        // le client sera retiré au prochain keepalive
                    }
                }
            }
        }
        return maj;
    }

    private List<Map<String, Object>> donneesFactices() {
        return List.of(
                niveauFactice("CHU-1",  "O_NEG",  "CGR",        2,  5, "BAS"),
                niveauFactice("CHU-1",  "A_POS",  "CGR",       12, 10, "MOYEN"),
                niveauFactice("CHU-1",  "B_POS",  "PLASMA",    20, 10, "HAUT"),
                niveauFactice("CRTS-1", "O_POS",  "PLAQUETTES", 5,  5, "MOYEN")
        );
    }

    private void envoyerMaj() {
        int t = tick.incrementAndGet();
        int quantite = t % 10;
        int seuilAlerte = 5;
        String niveau = quantite <= 2 ? "BAS" : "MOYEN";
        Map<String, Object> msg = niveauFactice("CHU-1", "O_NEG", "CGR", quantite, seuilAlerte, niveau);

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
                                               int quantite, int seuilAlerte, String niveau) {
        Integer surcharge = seuilsSurcharges.get(lieu + "|" + groupe + "|" + composant);
        if (surcharge != null) {
            seuilAlerte = surcharge;
            if (seuilAlerte <= 0) {
                niveau = "HAUT";
            } else if (quantite <= seuilAlerte) {
                niveau = "BAS";
            } else if (quantite <= 2 * seuilAlerte) {
                niveau = "MOYEN";
            } else {
                niveau = "HAUT";
            }
        }
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("lieuId",        lieu);
        map.put("lieuNom",       "Mock " + lieu);
        map.put("groupeSanguin", groupe);
        map.put("composant",     composant);
        map.put("quantite",      quantite);
        map.put("reserve",       0);
        map.put("enTransit",     0);
        map.put("enQualification", 0);
        map.put("seuilAlerte",   seuilAlerte);
        map.put("niveau",        niveau);
        map.put("timestamp",     Instant.now().toString());
        return map;
    }
}

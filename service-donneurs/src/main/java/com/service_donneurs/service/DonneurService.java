package com.service_donneurs.service;

import com.service_donneurs.dto.DonneurPage;
import com.service_donneurs.dto.DonneurRequest;
import com.service_donneurs.dto.DonneurResponse;
import com.service_donneurs.config.DonorIdentityProperties;
import com.service_donneurs.model.Donneur;
import com.service_donneurs.repository.DonneurRepository;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

@Service
public class DonneurService {

    private static final Set<String> GROUPES_SANGUINS_VALIDES = Set.of(
            "A_POS", "A_NEG", "B_POS", "B_NEG", "AB_POS", "AB_NEG", "O_POS", "O_NEG");

    private final DonneurRepository donneurRepository;
    private final DonorIdentityProperties donorIdentity;

    public DonneurService(
            DonneurRepository donneurRepository,
            DonorIdentityProperties donorIdentity) {
        this.donneurRepository = donneurRepository;
        this.donorIdentity = donorIdentity;
    }

    public List<DonneurResponse> getAll(String userId, String userRole) {
        return filter(userId, userRole, null, null, null);
    }

    /**
     * Filtered, paged list. A donor always sees only their own record and their
     * filters are ignored; staff and admins may filter by blood group, city and
     * exact CIN.
     */
    public DonneurPage search(
            String userId,
            String userRole,
            String groupe,
            String ville,
            String cin,
            int page,
            int size) {

        if (page < 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Page invalide");
        }
        if (size < 1 || size > 100) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Taille de page invalide (1-100)");
        }
        if (cin != null && !cin.isBlank() && !cin.matches("[0-9]{8}")) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "CIN invalide");
        }

        List<DonneurResponse> all = filter(userId, userRole, groupe, ville, cin);
        int from = Math.min(page * size, all.size());
        int to = Math.min(from + size, all.size());
        return new DonneurPage(
                all.subList(from, to),
                all.size());
    }

    public DonneurResponse getById(Long id, String userId, String userRole) {
        Donneur donneur = donneurRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Donneur introuvable"));
        requireReadAccess(donneur.getId(), userId, userRole);
        return toResponse(donneur);
    }

    private List<DonneurResponse> filter(
            String userId,
            String userRole,
            String groupe,
            String ville,
            String cin) {

        if (isStaff(userRole)) {
            boolean noFilter = isBlank(groupe) && isBlank(ville) && isBlank(cin);
            if (noFilter) {
                return donneurRepository.findAll().stream()
                        .map(this::toResponse)
                        .toList();
            }
            String groupeCible = normalized(groupe);
            String villeCible = normalized(ville);
            return donneurRepository.findAll().stream()
                    .filter(donneur -> groupeCible == null
                            || groupeCible.equals(normalized(donneur.getGroupeSanguin())))
                    .filter(donneur -> villeCible == null
                            || villeCible.equals(normalized(donneur.getVille())))
                    .filter(donneur -> isBlank(cin)
                            || Objects.equals(cin, donneur.getCin()))
                    .map(this::toResponse)
                    .toList();
        }
        if (!"DONOR".equalsIgnoreCase(userRole)) {
            throw forbiddenRead();
        }

        Long donorId = donorIdentity.resolveDonorId(userId)
                .orElseThrow(this::forbiddenRead);
        return donneurRepository.findById(donorId)
                .map(donneur -> List.of(toResponse(donneur)))
                .orElseGet(List::of);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static String normalized(String value) {
        return isBlank(value) ? null : value.trim().toUpperCase(Locale.ROOT);
    }

    /**
     * R10 — only the eight blood groups of the contract may be stored. Values
     * are normalised so "o_pos" and "O_POS" are the same group.
     */
    private static String requireValidGroupeSanguin(String groupeSanguin) {
        if (groupeSanguin == null || groupeSanguin.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Groupe sanguin obligatoire");
        }
        String normalized = groupeSanguin.trim().toUpperCase(Locale.ROOT);
        if (!GROUPES_SANGUINS_VALIDES.contains(normalized)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Groupe sanguin invalide");
        }
        return normalized;
    }

    public DonneurResponse create(DonneurRequest request) {

        if (request == null
                || request.cin() == null
                || !request.cin().matches("\\d{8}")
                || request.nom() == null
                || request.nom().isBlank()
                || request.prenom() == null
                || request.prenom().isBlank()
                || request.dateNaissance() == null
                || request.poidsKg() == null
                || request.groupeSanguin() == null
                || request.groupeSanguin().isBlank()) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Donneur invalide");
        }
        String groupeSanguin = requireValidGroupeSanguin(request.groupeSanguin());
        if (donneurRepository.findByCin(request.cin()).isPresent()) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "CIN déjà existant");
        }

        Donneur donneur = new Donneur();

        donneur.setCin(request.cin());
        donneur.setNom(request.nom());
        donneur.setPrenom(request.prenom());
        donneur.setDateNaissance(request.dateNaissance());
        donneur.setPoidsKg(request.poidsKg());
        donneur.setGroupeSanguin(groupeSanguin);
        donneur.setVille(request.ville());
        donneur.setTelephone(request.telephone());
        donneur.setPremierDon(
                request.premierDon() == null
                        ? Boolean.TRUE
                        : request.premierDon());

        return toResponse(
                donneurRepository.save(donneur));
    }

    public DonneurResponse update(
            Long id,
            DonneurRequest request,
            String userId,
            String userRole) {

        if (request == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Donneur invalide");
        }

        Donneur donneur = donneurRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Donneur introuvable"));
        requireMutationAccess(donneur.getId(), userId, userRole);

        String groupeSanguin = requireValidGroupeSanguin(request.groupeSanguin());
        donneur.setNom(request.nom());
        donneur.setPrenom(request.prenom());
        donneur.setPoidsKg(request.poidsKg());
        donneur.setVille(request.ville());
        donneur.setTelephone(request.telephone());
        donneur.setDateNaissance(
                request.dateNaissance());

        donneur.setGroupeSanguin(groupeSanguin);

        if (request.premierDon() != null) {
            donneur.setPremierDon(request.premierDon());
        }

        return toResponse(donneurRepository.save(donneur));
    }

    public void delete(Long id, String userId, String userRole) {
        Donneur donneur = donneurRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Donneur introuvable"));
        requireMutationAccess(donneur.getId(), userId, userRole);
        donneurRepository.delete(donneur);
    }

    private void requireMutationAccess(Long donneurId, String userId, String userRole) {
        boolean staff = isStaff(userRole);
        boolean owner = "DONOR".equalsIgnoreCase(userRole)
                && donorIdentity.matchesDonor(userId, donneurId);
        if (!staff && !owner) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Modification du donneur interdite");
        }
    }

    private void requireReadAccess(Long donneurId, String userId, String userRole) {
        if (!isStaff(userRole)
                && !("DONOR".equalsIgnoreCase(userRole)
                        && donorIdentity.matchesDonor(userId, donneurId))) {
            throw forbiddenRead();
        }
    }

    private boolean isStaff(String userRole) {
        return "STAFF_CENTRE".equalsIgnoreCase(userRole)
                || "ADMIN".equalsIgnoreCase(userRole);
    }

    private ResponseStatusException forbiddenRead() {
        return new ResponseStatusException(
                HttpStatus.FORBIDDEN,
                "Lecture du donneur interdite");
    }

    private DonneurResponse toResponse(Donneur donneur) {
        return new DonneurResponse(
                donneur.getId(),
                donneur.getCin(),
                donneur.getNom(),
                donneur.getPrenom(),
                donneur.getDateNaissance(),
                donneur.getPoidsKg(),
                donneur.getGroupeSanguin(),
                donneur.getVille(),
                donneur.getTelephone(),
                donneur.getPremierDon());
    }

}
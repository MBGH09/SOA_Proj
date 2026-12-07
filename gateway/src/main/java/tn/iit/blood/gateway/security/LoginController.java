package tn.iit.blood.gateway.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import tn.iit.blood.gateway.filter.RequestIdFilter;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Optional;
import java.util.UUID;

/**
 * Point d'entree de connexion (S2-07).
 *
 * <p>Compare les identifiants aux quatre utilisateurs de demonstration
 * configures par variables d'environnement, puis renvoie un JWT signe en
 * HS256 valable une heure. Un donneur enregistre se connecte avec son CIN
 * (8 chiffres) comme nom d'utilisateur et le mot de passe choisi a
 * l'inscription : Donneurs verifie ce mot de passe contre le hachage qu'il
 * detient, le Gateway ne stocke donc aucun mot de passe de donneur.</p>
 *
 * <p>Les erreurs passent par le gestionnaire JSON de S2-06 : 401 pour des
 * identifiants invalides, 400 pour une requete incomplete.</p>
 */
@RestController
@RequestMapping("/api/v1/auth")
public class LoginController {

    private static final Logger log = LoggerFactory.getLogger(LoginController.class);

    static final String MESSAGE_MISSING_CREDENTIALS =
            "Nom d'utilisateur et mot de passe obligatoires.";

    static final String MESSAGE_BAD_CREDENTIALS =
            "Identifiants invalides.";

    private final DemoUserService demoUsers;

    private final JwtTokenService tokens;

    private final DonneursDirectoryClient directory;

    public LoginController(DemoUserService demoUsers,
                           JwtTokenService tokens,
                           DonneursDirectoryClient directory) {
        this.demoUsers = demoUsers;
        this.tokens = tokens;
        this.directory = directory;
    }

    @PostMapping("/login")
    public Mono<LoginResponse> login(@RequestBody(required = false) LoginRequest request,
                                     ServerWebExchange exchange) {
        String requestId = ensureRequestId(exchange);

        if (request == null
                || !StringUtils.hasText(request.username())
                || !StringUtils.hasText(request.password())) {
            return Mono.error(new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, MESSAGE_MISSING_CREDENTIALS));
        }

        String username = request.username().trim();
        Optional<DemoUser> user = demoUsers.findByUsername(username);

        if (user.isPresent()) {
            if (!passwordMatches(request.password(), user.get().password())) {
                return badCredentials(requestId);
            }
            String token = UserRoles.HOPITAL.equals(user.get().role())
                    ? tokens.issueToken(user.get(), demoUsers.hospitalId())
                    : tokens.issueToken(user.get());
            log.info("Connexion reussie (role={}, requestId={})",
                    user.get().role(), requestId);
            return Mono.just(new LoginResponse(token));
        }

        // A registered donor signs in with its 8-digit CIN as username and the
        // password chosen at registration. Donneurs checks the password against
        // the hash it owns; the token subject is the donor id, which every
        // donor-scoped call already resolves.
        if (username.matches("\\d{8}")) {
            return directory.authenticate(username, request.password())
                    .map(donorId -> {
                        String token = tokens.issueToken(
                                String.valueOf(donorId), UserRoles.DONOR);
                        log.info("Connexion donneur reussie (requestId={})", requestId);
                        return new LoginResponse(token);
                    })
                    .switchIfEmpty(Mono.defer(() -> badCredentials(requestId)));
        }

        return badCredentials(requestId);
    }

    private static Mono<LoginResponse> badCredentials(String requestId) {
        log.warn("Echec de connexion (requestId={})", requestId);
        return Mono.error(new ResponseStatusException(
                HttpStatus.UNAUTHORIZED, MESSAGE_BAD_CREDENTIALS));
    }

    /**
     * Compare les mots de passe sans court-circuit evident. Les utilisateurs de
     * demonstration etant configures localement, ce mode reste volontairement
     * simple ; un stockage hache relevera d'un vrai annuaire.
     */
    private static boolean passwordMatches(String supplied, String expected) {
        return MessageDigest.isEqual(
                supplied.getBytes(StandardCharsets.UTF_8),
                expected.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Pose un identifiant de requete pour les chemins non routes par le
     * gateway, afin que le gestionnaire d'erreurs S2-06 puisse le reprendre.
     */
    private static String ensureRequestId(ServerWebExchange exchange) {
        String requestId = exchange.getRequest().getHeaders()
                .getFirst(RequestIdFilter.HEADER_NAME);
        if (!StringUtils.hasText(requestId)) {
            requestId = UUID.randomUUID().toString();
        }
        exchange.getResponse().getHeaders().set(RequestIdFilter.HEADER_NAME, requestId);
        return requestId;
    }
}

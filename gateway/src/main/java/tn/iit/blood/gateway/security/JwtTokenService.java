package tn.iit.blood.gateway.security;

import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;

/**
 * Emission des jetons JWT (S2-07).
 *
 * <p>Jeton signe en HS256 avec le secret partage {@code JWT_SECRET}, valable
 * une heure. Les claims sont {@code sub}, {@code role}, {@code iat} et
 * {@code exp}. Le compte hospitalier reçoit en plus le claim {@code hopitalId}
 * configuré, utilisé pour limiter ses demandes; l'identité donneur reste résolue
 * par le service Donneurs.</p>
 */
@Service
public class JwtTokenService {

    /** Nom du claim qui porte le role officiel. */
    public static final String ROLE_CLAIM = "role";

    /** Duree de validite exigee par l'enonce : une heure. */
    public static final Duration TOKEN_TTL = Duration.ofHours(1);

    private final JwtEncoder encoder;

    public JwtTokenService(JwtEncoder encoder) {
        this.encoder = encoder;
    }

    /** Signe un jeton pour un utilisateur de demonstration. */
    public String issueToken(DemoUser user) {
        return issueToken(user.username(), user.role());
    }

    /** Signe un jeton hospitalier avec son identifiant de lieu configuré. */
    public String issueToken(DemoUser user, String hospitalId) {
        Instant issuedAt = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject(user.username())
                .issuedAt(issuedAt)
                .expiresAt(issuedAt.plus(TOKEN_TTL))
                .claim(ROLE_CLAIM, user.role())
                .claim("hopitalId", hospitalId)
                .build();

        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    /**
     * Signe un jeton pour un sujet explicite. Un donneur connecte par CIN a
     * pour sujet son identifiant numerique, ce que Donneurs resout directement.
     */
    public String issueToken(String subject, String role) {
        Instant issuedAt = Instant.now();

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject(subject)
                .issuedAt(issuedAt)
                .expiresAt(issuedAt.plus(TOKEN_TTL))
                .claim(ROLE_CLAIM, role)
                .build();

        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }
}

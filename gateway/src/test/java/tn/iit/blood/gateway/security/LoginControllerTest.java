package tn.iit.blood.gateway.security;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Connexion (S2-07) : les quatre comptes de demonstration restent locaux, et un
 * donneur enregistre se connecte avec son CIN comme nom d'utilisateur et le mot
 * de passe choisi a l'inscription.
 *
 * <p>Le mot de passe du donneur est verifie par Donneurs, qui detient le
 * hachage : le Gateway ne compare plus a un mot de passe partage.</p>
 */
class LoginControllerTest {

    private final DemoUserService demoUsers = mock(DemoUserService.class);
    private final JwtTokenService tokens = mock(JwtTokenService.class);
    private final DonneursDirectoryClient directory = mock(DonneursDirectoryClient.class);
    private final LoginController controller =
            new LoginController(demoUsers, tokens, directory);

    private static MockServerWebExchange exchange() {
        return MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/v1/auth/login").build());
    }

    @Test
    void aRegisteredDonorSignsInWithItsCinAndPassword() {
        when(demoUsers.findByUsername("09123456")).thenReturn(Optional.empty());
        when(directory.authenticate("09123456", "motdepasse"))
                .thenReturn(Mono.just(7L));
        when(tokens.issueToken("7", UserRoles.DONOR)).thenReturn("jwt-donor");

        LoginResponse response = controller
                .login(new LoginRequest("09123456", "motdepasse"), exchange())
                .block();

        assertEquals("jwt-donor", response.token());
        verify(directory).authenticate("09123456", "motdepasse");
    }

    @Test
    void aWrongDonorPasswordIsUnauthorized() {
        when(demoUsers.findByUsername("09123456")).thenReturn(Optional.empty());
        when(directory.authenticate("09123456", "mauvais")).thenReturn(Mono.empty());

        ResponseStatusException error = assertThrows(
                ResponseStatusException.class,
                () -> controller
                        .login(new LoginRequest("09123456", "mauvais"), exchange())
                        .block());

        assertEquals(HttpStatus.UNAUTHORIZED, error.getStatusCode());
        verify(tokens, never()).issueToken(any(String.class), any(String.class));
    }

    @Test
    void aDemoUserStillSignsInLocally() {
        when(demoUsers.findByUsername("hopital")).thenReturn(Optional.of(
                new DemoUser("hopital", "hopital", "change-me", UserRoles.HOPITAL)));
        when(demoUsers.hospitalId()).thenReturn("lieu-chu-hbs");
        when(tokens.issueToken(any(DemoUser.class), eq("lieu-chu-hbs")))
                .thenReturn("jwt-hospital");

        LoginResponse response = controller
                .login(new LoginRequest("hopital", "change-me"), exchange())
                .block();

        assertEquals("jwt-hospital", response.token());
        verify(directory, never()).authenticate(any(), any());
    }
}

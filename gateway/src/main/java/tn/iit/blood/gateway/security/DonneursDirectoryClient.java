package tn.iit.blood.gateway.security;

import java.time.Duration;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientRequestException;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import org.springframework.web.server.ResponseStatusException;

import io.netty.channel.ChannelOption;
import reactor.core.publisher.Mono;
import reactor.netty.http.client.HttpClient;

/**
 * Verifies a registered donor's credentials for the donor login.
 *
 * <p>The Gateway authenticates the four demo users locally. A registered donor
 * signs in with its 8-digit CIN and the password chosen at registration: the
 * password is checked against the BCrypt hash stored by Donneurs, which owns
 * the data. The Gateway never receives a hash. The calls go to Donneurs
 * directly, with the internal headers the service expects.</p>
 */
@Component
public class DonneursDirectoryClient {

    private final WebClient webClient;

    public DonneursDirectoryClient(
            @Value("${DONNEURS_URL:http://service-donneurs:8081}") String baseUrl,
            @Value("${GATEWAY_CONNECT_TIMEOUT_MS:2000}") int connectTimeoutMs,
            @Value("${GATEWAY_RESPONSE_TIMEOUT:${GATEWAY_RESPONSE_TIMEOUT_MS:10000}ms}") Duration responseTimeout) {
        HttpClient httpClient = HttpClient.create()
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, connectTimeoutMs)
                .responseTimeout(responseTimeout);
        this.webClient = WebClient.builder()
                .baseUrl(baseUrl)
                .clientConnector(new ReactorClientHttpConnector(httpClient))
                .build();
    }

    /**
     * Checks a donor CIN and password against the hash stored by Donneurs.
     *
     * <p>A 401 (unknown CIN or wrong password) maps to an empty result so the
     * caller answers a single, uniform error and cannot tell the two cases
     * apart.</p>
     *
     * @return the donor id, or empty when the credentials are not valid
     * @throws ResponseStatusException 503 when Donneurs cannot answer
     */
    public Mono<Long> authenticate(String cin, String password) {
        return webClient.post()
                .uri("/api/v1/donneurs/authentification")
                .header("X-User-Id", "gateway")
                .header("X-User-Role", "ADMIN")
                .header("Content-Type", "application/json")
                .bodyValue(Map.of("cin", cin, "motDePasse", password))
                .retrieve()
                .bodyToMono(new ParameterizedTypeReference<Map<String, Object>>() {
                })
                .flatMap(payload -> {
                    Object id = payload.get("id");
                    return id instanceof Number number
                            ? Mono.just(number.longValue())
                            : Mono.empty();
                })
                .onErrorMap(WebClientRequestException.class, error -> new ResponseStatusException(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "Annuaire des donneurs indisponible."))
                .onErrorResume(WebClientResponseException.class, error -> Mono.empty());
    }
}

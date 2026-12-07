package tn.iit.blood.gateway.security;

import java.time.Duration;
import java.util.List;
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
 * Resolves a donor CIN to its id for the donor login.
 *
 * <p>The Gateway authenticates the four demo users locally. A registered donor
 * has no credentials yet (gap 7): for the demo, any existing donor may sign in
 * with its 8-digit CIN and the configured donor password. The resolution calls
 * Donneurs directly, with the internal headers the service expects.</p>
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
     * @return the donor id, or empty when no donor has this CIN
     * @throws ResponseStatusException 503 when Donneurs cannot answer
     */
    public Mono<Long> findDonorIdByCin(String cin) {
        return webClient.get()
                .uri(uri -> uri.path("/api/v1/donneurs")
                        .queryParam("cin", cin)
                        .queryParam("size", 1)
                        .build())
                .header("X-User-Id", "gateway")
                .header("X-User-Role", "ADMIN")
                .retrieve()
                .bodyToMono(new ParameterizedTypeReference<List<Map<String, Object>>>() {
                })
                .flatMap(donors -> {
                    if (donors.isEmpty()) {
                        return Mono.empty();
                    }
                    Object id = donors.get(0).get("id");
                    return id instanceof Number number ? Mono.just(number.longValue()) : Mono.empty();
                })
                .onErrorMap(WebClientRequestException.class, error -> new ResponseStatusException(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "Annuaire des donneurs indisponible."))
                .onErrorResume(WebClientResponseException.class, error -> Mono.empty());
    }
}
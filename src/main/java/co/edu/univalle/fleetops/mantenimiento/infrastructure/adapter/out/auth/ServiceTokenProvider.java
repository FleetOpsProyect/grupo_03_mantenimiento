package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.out.auth;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;

/**
 * Service token (OAuth2 client credentials) used to call other services through the API Gateway.
 *
 * <p>The token is kept in memory and reused until 5 minutes before it expires: Cognito charges for
 * every token it issues. Neither the secret nor the token are ever logged.
 */
@Component
public class ServiceTokenProvider {

    private static final Duration RENEW_BEFORE_EXPIRY = Duration.ofMinutes(5);

    private final RestClient restClient;
    private final String tokenUrl;
    private final String clientId;
    private final String clientSecret;
    private final Clock clock;

    private String cachedToken;
    private Instant renewAt = Instant.MIN;

    @Autowired
    public ServiceTokenProvider(RestClient.Builder builder,
                                @Value("${fleetops.m2m.token-url:}") String tokenUrl,
                                @Value("${fleetops.m2m.client-id:}") String clientId,
                                @Value("${fleetops.m2m.client-secret:}") String clientSecret) {
        this(builder.clone().build(), tokenUrl, clientId, clientSecret, Clock.systemUTC());
    }

    public ServiceTokenProvider(RestClient restClient, String tokenUrl, String clientId, String clientSecret,
                                Clock clock) {
        this.restClient = restClient;
        this.tokenUrl = tokenUrl;
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.clock = clock;
    }

    /** False when any setting is missing: callers then keep calling the services directly. */
    public boolean isEnabled() {
        return isSet(tokenUrl) && isSet(clientId) && isSet(clientSecret);
    }

    public synchronized String getToken() {
        if (cachedToken == null || !clock.instant().isBefore(renewAt)) {
            TokenResponse response = requestToken();
            if (response == null || response.accessToken() == null) {
                throw new IllegalStateException("Cognito no devolvió un access_token para la credencial de servicio");
            }
            cachedToken = response.accessToken();
            renewAt = clock.instant().plusSeconds(response.expiresIn()).minus(RENEW_BEFORE_EXPIRY);
        }
        return cachedToken;
    }

    /** Forgets the cached token, so the next call requests a new one. */
    public synchronized void invalidate() {
        cachedToken = null;
        renewAt = Instant.MIN;
    }

    private TokenResponse requestToken() {
        String credentials = Base64.getEncoder()
                .encodeToString((clientId + ":" + clientSecret).getBytes(StandardCharsets.UTF_8));
        return restClient.post()
                .uri(tokenUrl)
                .header(HttpHeaders.AUTHORIZATION, "Basic " + credentials)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body("grant_type=client_credentials")
                .retrieve()
                .body(TokenResponse.class);
    }

    private static boolean isSet(String value) {
        return value != null && !value.isBlank();
    }

    private record TokenResponse(@JsonProperty("access_token") String accessToken,
                                 @JsonProperty("expires_in") long expiresIn) {
    }
}

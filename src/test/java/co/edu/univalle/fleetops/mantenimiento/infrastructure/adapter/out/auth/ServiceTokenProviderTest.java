package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.out.auth;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class ServiceTokenProviderTest {

    private static final String TOKEN_URL = "https://auth.test/oauth2/token";

    private MockRestServiceServer server;
    private MutableClock clock;
    private ServiceTokenProvider provider;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        clock = new MutableClock(Instant.parse("2026-12-09T12:00:00Z"));
        provider = new ServiceTokenProvider(builder.build(), TOKEN_URL, "client-a", "secret-a", clock);
    }

    private void expectTokenRequest(String token, long expiresIn) {
        String basic = Base64.getEncoder().encodeToString("client-a:secret-a".getBytes(StandardCharsets.UTF_8));
        server.expect(once(), requestTo(TOKEN_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Basic " + basic))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_FORM_URLENCODED))
                .andExpect(content().string("grant_type=client_credentials"))
                .andRespond(withSuccess("{\"access_token\":\"" + token + "\",\"expires_in\":" + expiresIn
                        + ",\"token_type\":\"Bearer\"}", MediaType.APPLICATION_JSON));
    }

    @Test
    @DisplayName("Requests a token with client credentials and reuses it while it is valid")
    void shouldReuseCachedToken() {
        expectTokenRequest("token-1", 43200);

        assertThat(provider.getToken()).isEqualTo("token-1");
        clock.advance(Duration.ofHours(11));
        assertThat(provider.getToken()).isEqualTo("token-1");

        server.verify();
    }

    @Test
    @DisplayName("Requests a new token 5 minutes before the current one expires")
    void shouldRefreshTokenBeforeExpiry() {
        expectTokenRequest("token-1", 3600);
        expectTokenRequest("token-2", 3600);

        assertThat(provider.getToken()).isEqualTo("token-1");
        clock.advance(Duration.ofMinutes(55));
        assertThat(provider.getToken()).isEqualTo("token-2");

        server.verify();
    }

    @Test
    @DisplayName("After invalidate the next call requests a new token")
    void shouldRequestNewTokenAfterInvalidate() {
        expectTokenRequest("token-1", 43200);
        expectTokenRequest("token-2", 43200);

        assertThat(provider.getToken()).isEqualTo("token-1");
        provider.invalidate();
        assertThat(provider.getToken()).isEqualTo("token-2");

        server.verify();
    }

    @Test
    @DisplayName("It is disabled when any credential setting is blank")
    void shouldBeDisabledWithoutCredentials() {
        RestClient client = RestClient.create();
        assertThat(provider.isEnabled()).isTrue();
        assertThat(new ServiceTokenProvider(client, TOKEN_URL, "", "secret", clock).isEnabled()).isFalse();
        assertThat(new ServiceTokenProvider(client, TOKEN_URL, "client", " ", clock).isEnabled()).isFalse();
        assertThat(new ServiceTokenProvider(client, "", "client", "secret", clock).isEnabled()).isFalse();
    }

    /** Clock that tests can move forward. */
    static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant start) {
            this.now = start;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}

package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.out.auth;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class ServiceTokenInterceptorTest {

    private static final String URL = "https://gateway.test/vehicles";

    private ServiceTokenProvider tokenProvider;
    private MockRestServiceServer server;
    private RestClient client;

    @BeforeEach
    void setUp() {
        tokenProvider = mock(ServiceTokenProvider.class);
        RestClient.Builder builder = RestClient.builder().requestInterceptor(new ServiceTokenInterceptor(tokenProvider));
        server = MockRestServiceServer.bindTo(builder).build();
        client = builder.build();
    }

    @Test
    @DisplayName("Sends the service token as a Bearer header")
    void shouldAddBearerToken() {
        when(tokenProvider.getToken()).thenReturn("token-1");
        server.expect(requestTo(URL)).andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer token-1"))
                .andRespond(withSuccess());

        client.get().uri(URL).retrieve().toBodilessEntity();

        server.verify();
    }

    @Test
    @DisplayName("On 403 it renews the token once and retries with the new one")
    void shouldRetryOnceWithNewTokenOnForbidden() {
        when(tokenProvider.getToken()).thenReturn("expired", "fresh");
        server.expect(requestTo(URL)).andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer expired"))
                .andRespond(withStatus(HttpStatus.FORBIDDEN));
        server.expect(requestTo(URL)).andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer fresh"))
                .andRespond(withSuccess());

        assertThat(client.get().uri(URL).retrieve().toBodilessEntity().getStatusCode().value()).isEqualTo(200);

        verify(tokenProvider).invalidate();
        server.verify();
    }

    @Test
    @DisplayName("A second 403 is returned to the caller without retrying in a loop")
    void shouldNotRetryMoreThanOnce() {
        when(tokenProvider.getToken()).thenReturn("token-1", "token-2");
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.FORBIDDEN));
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.FORBIDDEN));

        assertThatThrownBy(() -> client.get().uri(URL).retrieve().toBodilessEntity())
                .isInstanceOf(HttpClientErrorException.Forbidden.class);

        verify(tokenProvider, times(1)).invalidate();
        server.verify();
    }
}

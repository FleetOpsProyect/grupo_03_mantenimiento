package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.out.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;

import java.io.IOException;

/**
 * Adds the service token to every request. On a 403 the token may have expired, so it requests a new
 * one and retries once; a second 403 means the credential lacks the scope of that route.
 */
public class ServiceTokenInterceptor implements ClientHttpRequestInterceptor {

    private static final Logger LOG = LoggerFactory.getLogger(ServiceTokenInterceptor.class);

    private final ServiceTokenProvider tokenProvider;

    public ServiceTokenInterceptor(ServiceTokenProvider tokenProvider) {
        this.tokenProvider = tokenProvider;
    }

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body, ClientHttpRequestExecution execution)
            throws IOException {
        request.getHeaders().setBearerAuth(tokenProvider.getToken());
        ClientHttpResponse response = execution.execute(request, body);
        if (response.getStatusCode().value() != HttpStatus.FORBIDDEN.value()) {
            return response;
        }
        response.close();
        tokenProvider.invalidate();
        request.getHeaders().remove(HttpHeaders.AUTHORIZATION);
        request.getHeaders().setBearerAuth(tokenProvider.getToken());
        ClientHttpResponse retried = execution.execute(request, body);
        if (retried.getStatusCode().value() == HttpStatus.FORBIDDEN.value()) {
            LOG.error("El API Gateway rechazó {} {} con 403 tras renovar el token: a la credencial de servicio "
                    + "le falta el scope de esa ruta", request.getMethod(), request.getURI().getPath());
        }
        return retried;
    }
}

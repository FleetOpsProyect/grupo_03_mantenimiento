package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.filter;

import co.edu.univalle.fleetops.mantenimiento.domain.model.AccessAuditLog;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.RecordAccessAuditUseCase;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.security.AuthenticatedTechnician;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.config.SecurityConfig;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Audits the critical (state-changing) actions of the service in {@code access_audit_log}: who did
 * it, on which resource, from which IP and with which result. Queries are not audited.
 *
 * <p>It runs inside the security chain right after the JWT is authenticated, so it also records
 * requests that authorization rejects (403). Recording is best effort: if it fails, the error is
 * logged and the client response is not affected. Request bodies are never stored.
 */
public class AccessAuditFilter extends OncePerRequestFilter {

    private static final Logger LOG = LoggerFactory.getLogger(AccessAuditFilter.class);

    private static final String ID = "[^/]+";
    private static final List<CriticalAction> CRITICAL_ACTIONS = List.of(
            new CriticalAction("POST", "/maintenance/inspections", "RUN_PREVENTIVE_INSPECTION"),
            new CriticalAction("POST", "/maintenance/rules", "CREATE_PREVENTIVE_RULE"),
            new CriticalAction("PUT", "/maintenance/rules/" + ID, "UPDATE_PREVENTIVE_RULE"),
            new CriticalAction("POST", "/maintenance", "CREATE_MANUAL_ORDER"),
            new CriticalAction("PUT", "/maintenance/" + ID + "/status", "UPDATE_ORDER_STATUS"),
            new CriticalAction("PUT", "/maintenance/" + ID + "/technician", "ASSIGN_TECHNICIAN"),
            new CriticalAction("POST", "/maintenance/" + ID + "/logs", "ADD_ORDER_LOG"),
            new CriticalAction("POST", "/technicians", "REGISTER_TECHNICIAN")
    );

    static final String SUCCESS = "SUCCESS";
    static final String DENIED = "DENIED";
    static final String FAILURE = "FAILURE";
    static final String ANONYMOUS = "ANONYMOUS";

    private final RecordAccessAuditUseCase recordAccessAudit;

    public AccessAuditFilter(RecordAccessAuditUseCase recordAccessAudit) {
        this.recordAccessAudit = recordAccessAudit;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        Optional<String> action = criticalAction(request.getMethod(), path);
        if (action.isEmpty()) {
            filterChain.doFilter(request, response);
            return;
        }

        boolean failed = true;
        try {
            filterChain.doFilter(request, response);
            failed = false;
        } finally {
            // An exception that escapes the chain ends as a 500 for the client.
            int status = failed ? HttpServletResponse.SC_INTERNAL_SERVER_ERROR : response.getStatus();
            record(request, path, action.get(), status);
        }
    }

    private void record(HttpServletRequest request, String path, String action, int status) {
        try {
            AccessAuditLog.AccessAuditLogBuilder log = AccessAuditLog.builder()
                    .action(action)
                    .resourceAccessed(path)
                    .httpMethod(request.getMethod())
                    .ipAddress(clientIp(request))
                    .userAgent(request.getHeader("User-Agent"))
                    .statusResult(result(status))
                    .details("{\"http_status\":" + status + "}");
            fillActor(log);
            recordAccessAudit.record(log.build());
        } catch (RuntimeException ex) {
            LOG.error("No se pudo registrar la auditoría de {} {}: {}", request.getMethod(), path, ex.getMessage());
        }
    }

    private static void fillActor(AccessAuditLog.AccessAuditLogBuilder log) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof Jwt jwt)) {
            log.actorType(ANONYMOUS);
            return;
        }
        boolean technician = hasRole(authentication, SecurityConfig.MAINTENANCE_TECHNICIAN);
        String actorType = technician ? SecurityConfig.MAINTENANCE_TECHNICIAN
                : hasRole(authentication, SecurityConfig.FLEET_ADMIN) ? SecurityConfig.FLEET_ADMIN
                : "AUTHENTICATED";
        String technicianId = jwt.getClaimAsString(AuthenticatedTechnician.TECHNICIAN_ID_CLAIM);
        log.actorType(actorType)
                .actorId(technician && technicianId != null && !technicianId.isBlank() ? technicianId : jwt.getSubject())
                .actorEmail(jwt.getClaimAsString("email"));
    }

    private static boolean hasRole(Authentication authentication, String role) {
        String authority = "ROLE_" + role;
        return authentication.getAuthorities().stream().anyMatch(a -> authority.equals(a.getAuthority()));
    }

    /** The API Gateway and nginx forward the original client IP as the first X-Forwarded-For entry. */
    private static String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }

    private static String result(int status) {
        if (status == HttpServletResponse.SC_UNAUTHORIZED || status == HttpServletResponse.SC_FORBIDDEN) {
            return DENIED;
        }
        return status < 400 ? SUCCESS : FAILURE;
    }

    private static Optional<String> criticalAction(String method, String path) {
        return CRITICAL_ACTIONS.stream()
                .filter(candidate -> candidate.matches(method, path))
                .map(CriticalAction::name)
                .findFirst();
    }

    private record CriticalAction(String method, Pattern path, String name) {

        CriticalAction(String method, String pathRegex, String name) {
            this(method, Pattern.compile(pathRegex), name);
        }

        boolean matches(String requestMethod, String requestPath) {
            return method.equalsIgnoreCase(requestMethod) && path.matcher(requestPath).matches();
        }
    }
}

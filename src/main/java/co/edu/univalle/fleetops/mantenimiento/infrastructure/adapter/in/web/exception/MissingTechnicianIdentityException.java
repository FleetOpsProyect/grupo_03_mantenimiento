package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.exception;

/**
 * El token de un técnico no trae un {@code custom:technician_id} válido, así que no se sabe qué técnico
 * de la base de datos es. Se traduce a HTTP 403.
 */
public class MissingTechnicianIdentityException extends RuntimeException {

    public static final String CODE = "TECHNICIAN_IDENTITY_MISSING";

    public MissingTechnicianIdentityException(String message) {
        super(message);
    }
}

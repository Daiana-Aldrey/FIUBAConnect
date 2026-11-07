package ar.edu.uba.fiuba.connect.notification.domain;

public enum NotificationType {
    CONNECTION_REQUEST("Nueva solicitud de conexión"),
    CONNECTION_ACCEPTED("Conexión aceptada"),
    CONNECTION_REJECTED("Solicitud de conexión rechazada"),
    NEW_MESSAGE("Nuevo mensaje"),
    MATCH_FOUND("Nuevo match relevante"),
    MATCH_UPDATED("Actualización de match"),
    CONTENT_COMMENTED("Nuevo comentario en tu contenido"),
    FOLLOWED_CONTENT("Contenido de materia/cátedra seguida"),
    ACADEMIC_REMINDER("Recordatorio de agenda"),
    POST_COMMENTED("Comentario en publicación"); // Compatibilidad histórica

    private final String defaultTitle;

    NotificationType(String defaultTitle) {
        this.defaultTitle = defaultTitle;
    }

    public String getDefaultTitle() {
        return defaultTitle;
    }

    public static NotificationType fromString(String value) {
        if (value == null) return null;
        try {
            return NotificationType.valueOf(value.toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}

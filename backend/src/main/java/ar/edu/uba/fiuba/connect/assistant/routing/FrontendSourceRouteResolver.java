package ar.edu.uba.fiuba.connect.assistant.routing;

import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.ResourceKind;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.SourceType;
import ar.edu.uba.fiuba.connect.assistant.application.AssistantPorts.SourceRouteResolver;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Construye y valida las rutas internas del frontend (CA 3). Las rutas espejan las registradas en
 * {@code frontend/src/App.tsx}; el asistente nunca devuelve una URL que no pase por acá.
 * Lógica pura (sin Spring context) para poder testearla con {@code new FrontendSourceRouteResolver()}.
 */
@Component
public class FrontendSourceRouteResolver implements SourceRouteResolver {

    private static final Pattern NUMERIC_ID = Pattern.compile("\\d{1,18}");

    /** Caracteres que deja sin escapar encodeURIComponent de JavaScript. */
    private static final String JS_UNRESERVED = "-_.!~*'()";

    /** Caracteres permitidos en query string de rutas internas generadas por el asistente. */
    private static final Pattern SAFE_QUERY = Pattern.compile("[A-Za-z0-9\\-_.~%=&]+");

    /** Segmento de materia: lo que produce encodeURIComponent (alfanumérico, marcas JS y %XX). */
    private static final String SUBJECT_SEGMENT = "(?:[A-Za-z0-9\\-_.!~*'()]|%[0-9A-Fa-f]{2})+";

    /** Whitelist de patrones de rutas registradas en App.tsx (zona autenticada y con onboarding completo). */
    private static final List<Pattern> VALID_ROUTES = List.of(
            Pattern.compile("/home"),
            Pattern.compile("/vida-universitaria"),
            Pattern.compile("/vida-universitaria/mapa"),
            Pattern.compile("/vida-universitaria/reviews"),
            Pattern.compile("/situacion-academica"),
            Pattern.compile("/agenda"),
            Pattern.compile("/conexiones"),
            Pattern.compile("/conexiones/chat"),
            Pattern.compile("/conexiones/chat/\\d{1,18}"),
            Pattern.compile("/conexiones/grupos-de-trabajo"),
            Pattern.compile("/vida-universitaria/grupos-de-trabajo"),
            Pattern.compile("/conexiones/cambio-comision"),
            Pattern.compile("/vida-universitaria/cambio-comision"),
            Pattern.compile("/planificador"),
            Pattern.compile("/foros"),
            Pattern.compile("/foros/c/\\d{1,18}"),
            Pattern.compile("/foros/m/" + SUBJECT_SEGMENT),
            Pattern.compile("/foros/p/\\d{1,18}"),
            Pattern.compile("/notificaciones"),
            Pattern.compile("/foros/notificaciones"),
            Pattern.compile("/biblioteca"),
            Pattern.compile("/actividad"),
            Pattern.compile("/perfil/datos-personales"),
            Pattern.compile("/perfil/\\d{1,18}"));

    @Override
    public Optional<String> resolve(SourceType type, ResourceKind resourceKind, String id) {
        return resolve(type, resourceKind, id, null, null, null);
    }

    @Override
    public Optional<String> resolve(SourceType type,
                                    ResourceKind resourceKind,
                                    String id,
                                    String subjectCode,
                                    String subjectName,
                                    String badge) {
        if (type == null) return Optional.empty();
        String route = switch (type) {
            case POST, MATERIAL -> isNumeric(id) ? "/foros/p/" + id.trim() : null;
            case SUBJECT -> hasText(id) ? subjectRoute(id.trim()) : null;
            case RESOURCE -> resourceRoute(resourceKind, id, subjectCode, subjectName, badge);
        };
        return Optional.ofNullable(route).filter(this::isValidRoute);
    }

    @Override
    public boolean isValidRoute(String route) {
        if (route == null || route.isBlank() || route.length() > 400) return false;
        if (!route.startsWith("/") || route.startsWith("//")) return false;
        // Rechaza esquemas, barras invertidas, fragmentos, espacios y segmentos de navegación relativa.
        if (route.contains("://") || route.contains("\\") || route.contains("#")
                || route.chars().anyMatch(Character::isWhitespace)) {
            return false;
        }
        int queryIndex = route.indexOf('?');
        String path = queryIndex >= 0 ? route.substring(0, queryIndex) : route;
        String query = queryIndex >= 0 ? route.substring(queryIndex + 1) : null;
        if (query != null && (query.isEmpty() || query.contains("?") || !SAFE_QUERY.matcher(query).matches())) {
            return false;
        }
        for (String segment : path.split("/")) {
            if (segment.equals(".") || segment.equals("..")) return false;
        }
        return VALID_ROUTES.stream().anyMatch(pattern -> pattern.matcher(path).matches());
    }

    /** Ruta del foro de una materia: {@code /foros/m/{encodeURIComponent(code)}}. */
    public static String subjectRoute(String subjectCode) {
        return "/foros/m/" + encodeUriComponent(subjectCode);
    }

    /** Ruta de reviews con materia (y opcionalmente comisión) preseleccionada. */
    public static String reviewsRoute(String subjectCode, String subjectName, String sectionId) {
        return withQueryParams("/vida-universitaria/reviews",
                "subjectCode", subjectCode,
                "subject", subjectName,
                "sectionId", sectionId);
    }

    /** Ruta de grupos de trabajo con materia preseleccionada. */
    public static String workGroupsRoute(String subjectCode, String subjectName) {
        return withQueryParams("/conexiones/grupos-de-trabajo",
                "subjectCode", subjectCode,
                "subject", subjectName);
    }

    /** Ruta de cambio de comisión con materia preseleccionada. */
    public static String courseExchangeRoute(String subjectCode, String subjectName) {
        return withQueryParams("/conexiones/cambio-comision",
                "subjectCode", subjectCode,
                "subject", subjectName);
    }

    /** Ruta de agenda académica (oportunidades, agenda personal o calendario general). */
    public static String agendaRoute(boolean opportunities, boolean personal) {
        if (opportunities) return "/agenda?tab=opportunities";
        if (personal) return "/agenda?view=mine";
        return "/agenda";
    }

    /** Ruta de notificaciones (preferencias/seguidos o bandeja general). */
    public static String notificationsRoute(boolean config) {
        return config ? "/notificaciones?config=true" : "/notificaciones";
    }

    /** Ruta del mapa interactivo de Sede Paseo Colón con piso y ambiente opcionales. */
    public static String campusMapRoute(String floorId, String placeId) {
        return withQueryParams("/vida-universitaria/mapa",
                "floor", floorId,
                "place", placeId);
    }

    private static String resourceRoute(ResourceKind kind,
                                        String id,
                                        String subjectCode,
                                        String subjectName,
                                        String badge) {
        if (kind == null) return null;
        return switch (kind) {
            case PROFESSORSHIP -> isNumeric(id) ? "/foros/c/" + id.trim() : null;
            case ACADEMIC_EVENT -> {
                if (badge != null && badge.startsWith("Oportunidad")) {
                    yield agendaRoute(true, false);
                }
                if ("Agenda personal".equalsIgnoreCase(badge)) {
                    yield agendaRoute(false, true);
                }
                yield "/agenda";
            }
            case WORK_GROUP -> workGroupsRoute(subjectCode, subjectName);
            case REVIEW -> {
                String sectionId = ("Comisión".equalsIgnoreCase(badge) && isNumeric(id)) ? id.trim() : null;
                yield reviewsRoute(subjectCode, subjectName, sectionId);
            }
            case COURSE_EXCHANGE -> courseExchangeRoute(subjectCode, subjectName);
            case ACADEMIC_STATUS -> "/situacion-academica";
            case NOTIFICATION -> "/notificaciones";
            case CONNECTION -> "/conexiones";
            case CAMPUS_MAP -> {
                if (hasText(id) && id.contains(":")) {
                    int sep = id.indexOf(':');
                    yield campusMapRoute(id.substring(0, sep), id.substring(sep + 1));
                }
                yield "/vida-universitaria/mapa";
            }
            case LIBRARY_ITEM -> isNumeric(id) ? "/biblioteca?item=" + id.trim() : "/biblioteca";
        };
    }

    private static String withQueryParams(String basePath, String... pairs) {
        StringBuilder query = new StringBuilder();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            String key = pairs[i];
            String value = pairs[i + 1];
            if (!hasText(key) || !hasText(value)) continue;
            if (!query.isEmpty()) query.append('&');
            query.append(key).append('=').append(encodeQueryValue(value.trim()));
        }
        return query.isEmpty() ? basePath : basePath + '?' + query;
    }

    private static String encodeQueryValue(String value) {
        StringBuilder out = new StringBuilder();
        for (byte b : value.getBytes(StandardCharsets.UTF_8)) {
            char c = (char) (b & 0xFF);
            boolean unreserved = (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                    || c == '-' || c == '_' || c == '.' || c == '~';
            if (unreserved && b >= 0) {
                out.append(c);
            } else {
                out.append('%').append(String.format("%02X", b & 0xFF));
            }
        }
        return out.toString();
    }

    private static boolean isNumeric(String id) {
        return id != null && NUMERIC_ID.matcher(id.trim()).matches();
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    /** Equivalente a encodeURIComponent de JavaScript, para que coincida con lo que arma el frontend. */
    static String encodeUriComponent(String value) {
        StringBuilder out = new StringBuilder();
        for (byte b : value.getBytes(StandardCharsets.UTF_8)) {
            char c = (char) (b & 0xFF);
            boolean unreserved = (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                    || JS_UNRESERVED.indexOf(c) >= 0;
            if (unreserved && b >= 0) {
                out.append(c);
            } else {
                out.append('%').append(String.format("%02X", b & 0xFF));
            }
        }
        return out.toString();
    }
}

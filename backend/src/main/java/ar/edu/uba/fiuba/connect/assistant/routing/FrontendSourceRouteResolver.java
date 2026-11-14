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

    /** Segmento de materia: lo que produce encodeURIComponent (alfanumérico, marcas JS y %XX). */
    private static final String SUBJECT_SEGMENT = "(?:[A-Za-z0-9\\-_.!~*'()]|%[0-9A-Fa-f]{2})+";

    /** Whitelist de patrones de rutas registradas en App.tsx (zona autenticada y con onboarding completo). */
    private static final List<Pattern> VALID_ROUTES = List.of(
            Pattern.compile("/home"),
            Pattern.compile("/vida-universitaria"),
            Pattern.compile("/vida-universitaria/reviews"),
            Pattern.compile("/situacion-academica"),
            Pattern.compile("/agenda"),
            Pattern.compile("/conexiones"),
            Pattern.compile("/conexiones/grupos-de-trabajo"),
            Pattern.compile("/conexiones/cambio-comision"),
            Pattern.compile("/planificador"),
            Pattern.compile("/foros"),
            Pattern.compile("/foros/c/\\d{1,18}"),
            Pattern.compile("/foros/m/" + SUBJECT_SEGMENT),
            Pattern.compile("/foros/p/\\d{1,18}"),
            Pattern.compile("/notificaciones"),
            Pattern.compile("/perfil/datos-personales"),
            Pattern.compile("/perfil/\\d{1,18}"));

    @Override
    public Optional<String> resolve(SourceType type, ResourceKind resourceKind, String id) {
        if (type == null) return Optional.empty();
        String route = switch (type) {
            case POST, MATERIAL -> isNumeric(id) ? "/foros/p/" + id.trim() : null;
            case SUBJECT -> hasText(id) ? subjectRoute(id.trim()) : null;
            case RESOURCE -> resourceRoute(resourceKind, id);
        };
        return Optional.ofNullable(route).filter(this::isValidRoute);
    }

    @Override
    public boolean isValidRoute(String route) {
        if (route == null || route.isBlank() || route.length() > 300) return false;
        if (!route.startsWith("/") || route.startsWith("//")) return false;
        // Rechaza esquemas, barras invertidas, querys/fragmentos, espacios y segmentos de navegación relativa.
        if (route.contains("://") || route.contains("\\") || route.contains("?") || route.contains("#")) return false;
        for (String segment : route.split("/")) {
            if (segment.equals(".") || segment.equals("..")) return false;
        }
        return VALID_ROUTES.stream().anyMatch(pattern -> pattern.matcher(route).matches());
    }

    /** Ruta del foro de una materia: {@code /foros/m/{encodeURIComponent(code)}}. */
    public static String subjectRoute(String subjectCode) {
        return "/foros/m/" + encodeUriComponent(subjectCode);
    }

    private static String resourceRoute(ResourceKind kind, String id) {
        if (kind == null) return null;
        return switch (kind) {
            case PROFESSORSHIP -> isNumeric(id) ? "/foros/c/" + id.trim() : null;
            case ACADEMIC_EVENT -> "/agenda";
            case WORK_GROUP -> "/conexiones/grupos-de-trabajo";
            case REVIEW -> "/vida-universitaria/reviews";
            case COURSE_EXCHANGE -> "/conexiones/cambio-comision";
            case ACADEMIC_STATUS -> "/situacion-academica";
            case NOTIFICATION -> "/notificaciones";
            case CONNECTION -> "/conexiones";
        };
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

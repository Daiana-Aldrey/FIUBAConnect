package ar.edu.uba.fiuba.connect.assistant.routing;

import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.AcademicContext;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.AssistantSource;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.ChatMessage;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.ChatRole;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.PlatformAction;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.PlatformActionType;
import ar.edu.uba.fiuba.connect.assistant.application.AssistantPorts.ActionRouter;
import ar.edu.uba.fiuba.connect.assistant.application.AssistantPorts.SourceRouteResolver;
import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import static ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.PlatformActionType.*;

/**
 * Detector de intención por reglas (CA 6): deriva al estudiante a funcionalidades reales de FIUBA Connect.
 * Normaliza el texto (minúsculas, sin tildes) y evalúa primero la consulta; si no detecta nada mira los
 * últimos mensajes del estudiante en el historial (consultas de seguimiento tipo "sí, quiero hacerlo").
 * Lógica pura: {@code new KeywordActionRouter(new FrontendSourceRouteResolver())}.
 */
@Component
public class KeywordActionRouter implements ActionRouter {

    public static final int MAX_ACTIONS = 3;
    /** Cantidad de mensajes previos del estudiante que se consideran cuando la consulta no tiene intención. */
    private static final int HISTORY_USER_MESSAGES = 2;

    private static final String MATERIAL_WORDS =
            "(apunte|apuntes|material|materiales|resumen|resumenes|parcial|parciales|final|finales|ejercicio|ejercicios|guia|guias|archivo|pdf|notas)";

    // --- reglas (todas sobre texto normalizado: minúsculas, sin tildes, solo alfanumérico) ---
    private static final Pattern UPLOAD = p(
            "\\b(subir|subo|sube|suba|compartir|comparto|cargar|cargo|aportar|aporto|publicar|publico|adjuntar)\\b.*\\b" + MATERIAL_WORDS + "\\b"
                    + "|\\b" + MATERIAL_WORDS + "\\b.*\\b(subir|compartir|cargar|aportar|publicar)\\b");
    private static final Pattern ASK = p(
            "\\b(preguntar|pregunto|pregunta|hacer una consulta|hacer una pregunta|tengo una duda|tengo una consulta"
                    + "|crear (una |un )?(publicacion|consulta|pregunta|post)|publicar (una |un )?(consulta|pregunta|duda|publicacion)"
                    + "|nueva (consulta|publicacion|pregunta))\\b");
    private static final Pattern WORK_GROUP = p(
            "\\b(grupos? de trabajo|grupo para (el |la |un )?(tp|trabajo)|grupos? (de|del|para) (tp|tps)|companeros? (para|de) (el |la )?(tp|trabajo)"
                    + "|(buscar|busco|armar|formar|encontrar|necesito|quiero) (un )?grupo|con quien (hacer|hago|armar) (el |la )?(tp|trabajo)"
                    + "|hay grupos?|grupos? disponibles?|grupo disponible|unirme a un grupo|sumarme a un grupo|buscando gente|busco grupo|buscar grupo"
                    + "|grupo.*\\b(tp|tps|trabajo practico|trabajos practicos)\\b|\\b(tp|tps|trabajo practico)\\b.*grupo)\\b");
    private static final Pattern ACADEMIC_STATUS = p(
            "\\b(correlativ\\w*|que puedo cursar|que materias? puedo|que me conviene cursar|que me conviene|materias? aprob\\w*|aprobe"
                    + "|estoy cursando|tengo en curso|materias? en curso|que curso|que me falta|cuanto me falta"
                    + "|situacion academica|avance( de (la )?carrera)?|creditos?|habilitad\\w*|puedo cursar"
                    + "|que cursar|mi carrera|mi promedio|finales pendientes|mi plan( de estudios)?|cargar( mi)? plan|que materias? me quedan|me puedo anotar|puedo anotarme)\\b");
    private static final Pattern PLAN = p(
            "\\b(horarios?|armar (mi |la |el |una )?(cursada|cuatrimestre|horario)|planific\\w*|planificador|inscribirme|inscribir"
                    + "|organizar (mi )?(cursada|cuatrimestre))\\b");
    private static final Pattern AGENDA = p(
            "\\b(fechas?|calendario|eventos?|agenda|inscripcion|inscripciones|oportunidad\\w*|talleres?|charlas?|actividades?|pasantias?|becas?|ferias?|cuando (es|son|empieza|empiezan|abre|abren|cierra|cierran|hay))\\b");
    private static final Pattern COMMISSION = p(
            "\\b(cambios? de (comision|comisiones|curso|cursos|turno|turnos)|cambiar(me|se)?( de)? (comision|comisiones|curso|cursos|turno|turnos)"
                    + "|intercambi\\w*( de)? (comision|comisiones|curso|cursos)?|permuta\\w*|solicitud(es)? de cambio)\\b");
    private static final Pattern REVIEWS = p(
            "\\b((opin\\w*|resen\\w*|review\\w*|calific\\w*|recomend\\w*|que tal|como es|como son)\\b.*\\b(docente|docentes|profe|profes|profesor|profesores|catedra|catedras|curso|cursos)"
                    + "|(docente|docentes|profe|profes|profesor|profesores|catedra|catedras|curso|cursos)\\b.*\\b(opin\\w*|resen\\w*|review\\w*|calific\\w*|recomend\\w*|que tal|como es|como son)"
                    + "|opin\\w* (de|sobre) [a-z0-9]{2,}"
                    + "|mejor (catedra|curso)|que (catedras?|cursos?) (elegir|me conviene|elijo|hay|recomendas?)|resenas?|reviews?|catedra|catedras|curso|cursos)\\b");
    private static final Pattern CONNECTIONS = p(
            "\\b(conexiones?|conectar\\w*|solicitud\\w* de conexion|solicitud\\w* pendientes?|mis solicitudes|tengo solicitudes|matches? sugeridos?|companeros?|estudiantes?|buscar gente|conocer gente|red de contactos)\\b");
    private static final Pattern NOTIFICATIONS = p(
            "\\b(notificacion\\w*|avisos?|alertas?|preferencias? de notificacion\\w*|espacios? seguidos?|seguir (una |las? )?(materia|materias|catedra|catedras)|dejar de seguir|(que |cuales )?(materias?|catedras?|espacios?) (estoy siguiendo|sigo)|mis espacios seguidos)\\b");
    private static final Pattern PROFILE = p(
            "\\b(mi perfil|datos personales|editar perfil|cambiar (mi )?(avatar|foto|carrera|nombre|telefono|bio|descripcion)|redes sociales|mis intereses)\\b");
    private static final Pattern FORUMS = p("\\b(foro|foros|ver publicaciones|explorar publicaciones)\\b");
    private static final Pattern MATERIAL_SEARCH = p(
            "\\b(parcial|parciales|parcialito|parcialitos|final|finales|examen|examenes|apunte|apuntes|resumen|resumenes|ejercicio|ejercicios|material|materiales|guia|guias)\\b");

    private final SourceRouteResolver routes;

    public KeywordActionRouter(SourceRouteResolver routes) {
        this.routes = routes;
    }

    @Override
    public List<PlatformAction> suggest(String query, List<ChatMessage> history, AcademicContext context,
                                        List<AssistantSource> sources) {
        List<AssistantSource> safeSources = sources == null ? List.of() : sources;
        String normQuery = normalize(query);
        Set<PlatformActionType> detected = detect(normQuery);
        String intentText = normQuery;
        if (detected.isEmpty() && isFollowUpOrReferential(normQuery)) {
            // Consulta de seguimiento: se usan los últimos mensajes del estudiante solo si la consulta es elíptica o referencial.
            List<String> previous = lastUserMessages(history);
            for (String text : previous) {
                detected = detect(text);
                if (!detected.isEmpty()) {
                    intentText = intentText + " " + text;
                    break;
                }
            }
        }
        if (detected.isEmpty()) return List.of();

        String context1 = intentText + " " + String.join(" ", lastUserMessages(history));
        AssistantSource subject = detectSubject(context1, safeSources);

        Map<PlatformActionType, PlatformAction> actions = new LinkedHashMap<>();
        for (PlatformActionType type : detected) {
            PlatformAction action = build(type, subject, context);
            if (action != null && routes.isValidRoute(action.route())) {
                actions.putIfAbsent(type, action);
            }
            if (actions.size() == MAX_ACTIONS) break;
        }
        return List.copyOf(actions.values());
    }

    /** Tipos de acción detectados, en orden de prioridad. */
    Set<PlatformActionType> detect(String text) {
        Set<PlatformActionType> found = EnumSet.noneOf(PlatformActionType.class);
        if (text == null || text.isBlank()) return found;
        // Se mantiene el orden de prioridad mediante una lista ordenada.
        List<PlatformActionType> ordered = new ArrayList<>();
        boolean upload = UPLOAD.matcher(text).find();
        if (upload) ordered.add(UPLOAD_MATERIAL);
        if (ASK.matcher(text).find()) ordered.add(ASK_QUESTION);
        boolean commission = COMMISSION.matcher(text).find();
        if (commission) ordered.add(COMMISSION_EXCHANGE);
        boolean reviews = REVIEWS.matcher(text).find()
                && (!commission || text.matches(".*\\b(reviews?|resenas?|calific\\w*|puntaje|opin\\w*)\\b.*"));
        if (reviews) {
            ordered.add(VIEW_REVIEWS);
            ordered.add(BROWSE_FORUMS);
        }
        if (WORK_GROUP.matcher(text).find() && !reviews) ordered.add(FIND_WORK_GROUP);
        if (ACADEMIC_STATUS.matcher(text).find()) ordered.add(VIEW_ACADEMIC_STATUS);
        if (PLAN.matcher(text).find()) ordered.add(PLAN_SCHEDULE);
        if (AGENDA.matcher(text).find()) ordered.add(VIEW_AGENDA);
        if (NOTIFICATIONS.matcher(text).find()) ordered.add(VIEW_NOTIFICATIONS);
        if (PROFILE.matcher(text).find()) ordered.add(EDIT_PROFILE);
        if (CONNECTIONS.matcher(text).find() && !ordered.contains(FIND_WORK_GROUP) && !ordered.contains(VIEW_NOTIFICATIONS)) ordered.add(VIEW_CONNECTIONS);
        if (FORUMS.matcher(text).find() && !ordered.contains(BROWSE_FORUMS)) ordered.add(BROWSE_FORUMS);
        if (ordered.isEmpty() && MATERIAL_SEARCH.matcher(text).find()) ordered.add(BROWSE_FORUMS);
        // Set con orden de inserción para respetar prioridades (EnumSet ordena por declaración).
        return new java.util.LinkedHashSet<>(ordered);
    }

    private static boolean isFollowUpOrReferential(String normText) {
        if (normText == null || normText.isBlank()) return false;
        if (normText.matches(".*\\b(si|dale|bueno|como hago|donde|donde esta|me interesa|mostrame|como es|como sigo|quiero|pasame|link|enlace|ver mas|esa|ese|de la misma|el mismo|modalidad|tiene|tienen|cursada|horarios?|sedes?)\\b.*")) {
            return true;
        }
        return normText.split("\\s+").length <= 3;
    }

    private PlatformAction build(PlatformActionType type, AssistantSource subject, AcademicContext context) {
        String subjectRoute = subject == null ? null : FrontendSourceRouteResolver.subjectRoute(subject.subjectCode());
        String subjectName = subject == null || isBlank(subject.subjectName()) ? null : subject.subjectName();
        return switch (type) {
            case UPLOAD_MATERIAL -> new PlatformAction(
                    subjectName == null ? "Subir material" : "Subir material a " + subjectName,
                    "Compartí un apunte, resumen o ejercicio resuelto en el foro de la materia.",
                    subjectRoute != null ? subjectRoute : "/foros", type);
            case ASK_QUESTION -> new PlatformAction(
                    subjectName == null ? "Hacer una consulta" : "Consultar en " + subjectName,
                    "Creá una publicación con tu consulta en el foro para que la comunidad te responda.",
                    subjectRoute != null ? subjectRoute : "/foros", type);
            case BROWSE_FORUMS -> new PlatformAction(
                    subjectName == null ? "Explorar foros" : "Explorar foro de " + subjectName,
                    "Recorré los foros de materias y cátedras.",
                    subjectRoute != null ? subjectRoute : "/foros", type);
            case FIND_WORK_GROUP -> new PlatformAction("Buscar grupo de trabajo",
                    "Encontrá compañeros para armar un grupo de TP.", "/conexiones/grupos-de-trabajo", type);
            case VIEW_ACADEMIC_STATUS -> {
                if (context != null && !context.complete()) {
                    yield new PlatformAction(
                            "Cargar plan y situación académica",
                            "Seleccioná tu carrera, plan y materias aprobadas para ver qué podés cursar.",
                            "/situacion-academica",
                            type
                    );
                }
                yield new PlatformAction("Ver situación académica",
                        "Revisá tus materias aprobadas, correlativas y cuáles podés cursar.", "/situacion-academica", type);
            }
            case PLAN_SCHEDULE -> new PlatformAction("Armar mi cursada",
                    "Planificá horarios y comisiones del cuatrimestre.", "/planificador", type);
            case VIEW_AGENDA -> new PlatformAction("Ver agenda académica",
                    "Consultá fechas, inscripciones y eventos del calendario.", "/agenda", type);
            case COMMISSION_EXCHANGE -> new PlatformAction("Cambio de comisión",
                    "Buscá a alguien con quien intercambiar tu comisión.", "/conexiones/cambio-comision", type);
            case VIEW_REVIEWS -> new PlatformAction("Ver reviews de docentes y cátedras",
                    "Leé las opiniones de otros estudiantes sobre docentes y cátedras.", "/vida-universitaria/reviews", type);
            case VIEW_CONNECTIONS -> new PlatformAction("Ver conexiones",
                    "Conectá con otros estudiantes.", "/conexiones", type);
            case VIEW_NOTIFICATIONS -> new PlatformAction("Notificaciones y preferencias",
                    "Revisá tus avisos, configurá qué notificaciones recibir y administrá tus materias seguidas.",
                    "/notificaciones", type);
            case EDIT_PROFILE -> new PlatformAction("Editar mi perfil",
                    "Actualizá tus datos personales, carrera, avatar y redes sociales.",
                    "/perfil/datos-personales", type);
        };
    }

    /** Materia mencionada por nombre en la conversación; si no, la de la primera fuente que tenga materia. */
    private static AssistantSource detectSubject(String normalizedText, List<AssistantSource> sources) {
        for (AssistantSource source : sources) {
            if (source == null || isBlank(source.subjectCode())) continue;
            String name = normalize(source.subjectName());
            if (name.length() >= 3 && (" " + normalizedText + " ").contains(" " + name + " ")) return source;
        }
        for (AssistantSource source : sources) {
            if (source != null && !isBlank(source.subjectCode())) return source;
        }
        return null;
    }

    private static List<String> lastUserMessages(List<ChatMessage> history) {
        if (history == null) return List.of();
        List<String> out = new ArrayList<>();
        for (int i = history.size() - 1; i >= 0 && out.size() < HISTORY_USER_MESSAGES; i--) {
            ChatMessage message = history.get(i);
            if (message != null && message.role() == ChatRole.USER && !isBlank(message.content())) {
                out.add(normalize(message.content()));
            }
        }
        return out;
    }

    /** Minúsculas, sin tildes ni puntuación, espacios colapsados. */
    static String normalize(String text) {
        if (text == null) return "";
        String decomposed = Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        return decomposed.replaceAll("\\p{M}+", "")
                .replaceAll("[^a-z0-9]+", " ")
                .trim();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static Pattern p(String regex) {
        return Pattern.compile(regex);
    }
}

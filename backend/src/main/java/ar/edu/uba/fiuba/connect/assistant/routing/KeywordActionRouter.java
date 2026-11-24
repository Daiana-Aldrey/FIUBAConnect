package ar.edu.uba.fiuba.connect.assistant.routing;

import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.AcademicContext;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.AssistantSource;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.ChatMessage;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.ChatRole;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.PlatformAction;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.PlatformActionType;
import ar.edu.uba.fiuba.connect.assistant.application.AssistantPorts.ActionRouter;
import ar.edu.uba.fiuba.connect.assistant.application.AssistantPorts.SourceRouteResolver;
import ar.edu.uba.fiuba.connect.assistant.retrieval.CampusMapCatalog;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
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
                    + "|(creo|crear|hago|hacer|armo|armar) (una |un )?(publicacion|consulta|pregunta|post)"
                    + "|(publico|publicar|escribo|escribir) (una |un )?(consulta|pregunta|duda|publicacion|post)"
                    + "|nueva (consulta|publicacion|pregunta))\\b");
    private static final Pattern WORK_GROUP = p(
            "\\b(grupos? de trabajo|grupo para (el |la |un )?(tp|trabajo)|grupos? (de|del|para) (tp|tps)|companeros? (para|de) (el |la )?(tp|trabajo)"
                    + "|(buscar|busco|armar|armo|formar|formo|crear|creo|publicar|publico|encontrar|encuentro|necesito|quiero|sumarme|sumo|unirme|uno) (a )?(un )?grupo|con quien (hacer|hago|armar) (el |la )?(tp|trabajo)"
                    + "|hay grupos?|grupos? disponibles?|grupo disponible|unirme a un grupo|sumarme a un grupo|buscando gente|busco grupo|buscar grupo"
                    + "|grupo.*\\b(tp|tps|trabajo practico|trabajos practicos)\\b|\\b(tp|tps|trabajo practico)\\b.*grupo)\\b");
    private static final Pattern ACADEMIC_STATUS = p(
            "\\b(correlativ\\w*|que puedo cursar|que materias? puedo|que me conviene cursar|que me conviene|materias? aprob\\w*|aprobe"
                    + "|estoy cursando|tengo en curso|materias? en curso|que curso|que me falta|cuanto me falta"
                    + "|situacion academica|avance( de (la )?carrera)?|creditos?|habilitad\\w*|puedo cursar"
                    + "|que cursar|mi carrera|mi promedio|finales pendientes|(que|cuales|cuantos) finales (debo|tengo|me faltan|me quedan)"
                    + "|mi plan( de estudios)?|cargar( mi)? plan|que materias? me quedan|me puedo anotar|puedo anotarme)\\b");
        private static final Pattern PLAN = p(
            "\\b(horarios?|(?:armar|armo|armamos) (?:mi |la |el |una )?(?:cursada|cuatrimestre|horario|horarios)"
                    + "|combin(?:ar|o|acion)\\b.*\\b(?:horarios?|comision\\w*|materias?|cursada)"
                    + "|(?:no )?se (?:me )?(?:pise[ns]?|superponga[ns]?|choque[ns]?)\\b.*\\b(?:clase\\w*|comision\\w*|horario\\w*|teorica\\w*|practica\\w*|materia\\w*)"
                    + "|(?:clase\\w*|comision\\w*|horario\\w*)\\b.*\\b(?:no )?se (?:me )?(?:pise[ns]?|superponga[ns]?|choque[ns]?)"
                    + "|planific\\w*|planificador|inscribirme|inscribir"
                    + "|organizar (?:mi )?(?:cursada|cuatrimestre))\\b");
    private static final Pattern AGENDA = p(
            "\\b(fechas?|calendario|eventos?|agenda|inscripcion|inscripciones|desinscripcion|desinscripciones|desinscrib\\w*"
                    + "|oportunidad\\w*|talleres?|charlas?|actividades?|pasantias?|becas?|ferias?|hackathon(?:es)?"
                    + "|cuando (es|son|empieza|empiezan|hay|puedo|me puedo)"
                    + "|cuando (abre|abren|cierra|cierran)(?!.*\\b(comedor|biblioteca|facultad|sede|fotocopiadora|eudeba|departamento|laboratorio)\\b))\\b");
    private static final Pattern COMMISSION = p(
            "\\b(cambios? de (comision|comisiones|curso|cursos|turno|turnos)|cambiar(me|se)?( de)? (comision|comisiones|curso|cursos|turno|turnos)"
                    + "|cambio (me |se )?de (comision|comisiones|curso|cursos|turno|turnos)"
                    + "|intercambi\\w*( de)? (comision|comisiones|curso|cursos)?|permuta\\w*|solicitud(es)? de cambio)\\b");
    private static final Pattern REVIEWS = p(
            "\\b((opin\\w*|resen\\w*|review\\w*|calific\\w*|recomend\\w*|que tal|como es|como son)\\b.*\\b(docente|docentes|profe|profes|profesor|profesores|catedra|catedras|curso|cursos|comision|comisiones)"
                    + "|(docente|docentes|profe|profes|profesor|profesores|catedra|catedras|curso|cursos|comision|comisiones)\\b.*\\b(opin\\w*|resen\\w*|review\\w*|calific\\w*|recomend\\w*|que tal|como es|como son)"
                    + "|opin\\w* (de|sobre) [a-z0-9]{2,}"
                    + "|mejor (catedra|curso)|que (catedras?|cursos?) (elegir|me conviene|elijo|hay|recomendas?)|resenas?|reviews?|catedra|catedras|curso|cursos|modalidad|que horarios? (tiene|tienen)|horarios? (de|para) (la )?(catedra|materia|curso|comision))\\b");
    private static final Pattern OPPORTUNITIES = p(
            "\\b(oportunidad\\w*|talleres?|charlas?|actividades?|pasantias?|becas?|ferias?|hackathon(?:es)?)\\b");
    private static final Pattern PERSONAL_AGENDA = p(
            "\\b(mi agenda|agenda personal|mis eventos|mis recordatorios|recordatorios?)\\b");
    private static final Pattern NOTIFICATION_CONFIG = p(
            "\\b(configur\\w*|preferencias?|administr\\w*|activ\\w*|desactiv\\w*|silenci\\w*|seguir|dejar de seguir|espacios? seguidos?|(las |que )?materias? que sigo|que materias?.*sigo)\\b");
    private static final Pattern CONNECTIONS = p(
            "\\b(conexiones?|conectar\\w*|solicitud\\w* de conexion|solicitud\\w* pendientes?|mis solicitudes|tengo solicitudes|matches? sugeridos?|companeros?|estudiantes?|buscar gente|conocer gente|red de contactos)\\b");
    private static final Pattern NOTIFICATIONS = p(
            "\\b(notificacion\\w*|avisos?|alertas?|preferencias? de notificacion\\w*|espacios? seguidos?|seguir (una |las? )?(materia|materias|catedra|catedras)|dejar de seguir|(que |cuales )?(materias?|catedras?|espacios?) (estoy siguiendo|sigo)|mis espacios seguidos)\\b");
    private static final Pattern PROFILE = p(
            "\\b(mi perfil|datos personales|mis datos|informacion personal|mi informacion|mi contexto|contexto personal"
                    + "|(edito|editar|modifico|modificar|actualizo|actualizar|cambio|cambiar|completo|completar|veo|ver)\\b.*\\b(perfil|datos personales|mis datos|informacion personal|mi informacion|mi contexto|contexto personal|avatar|foto|intereses?|carrera|nombre|apellido|telefono|bio|biografia|descripcion|redes?)"
                    + "|personaliz\\w*.*avatar|subir.*foto|redes sociales|(mis )?intereses)\\b");
    private static final Pattern LIBRARY = p(
            "\\b(mi biblioteca|en la biblioteca|biblioteca personal|guardad[oa]s? en (?:mi )?biblioteca|guarde en (?:mi )?biblioteca"
                    + "|mis favoritos|guardad[oa]s? en favoritos|guarde en favoritos|mis apuntes guardados|materiales? guardados?)\\b");
    private static final Pattern ACTIVITY = p(
            "\\b(mi actividad|historial de actividad|mis publicaciones|mis posts|que publique|(?:publicaciones|posts) (?:que )?hice(?: en el foro)?|mis comentarios|mis aportes)\\b");
    private static final Pattern CHAT = p(
            "\\b(mis mensajes|mensajes privados|mensajes sin leer|tengo mensajes|alguien me (?:escribio|mando(?: un)? mensaje)|me mandaron(?: un)? mensaje|mis chats|bandeja de mensajes)\\b");
    private static final Pattern FORUMS = p("\\b(foro|foros|ver publicaciones|explorar publicaciones)\\b");
    private static final Pattern MATERIAL_SEARCH = p(
            "\\b(parcial|parciales|parcialito|parcialitos|final|finales|examen|examenes|apunte|apuntes|resumen|resumenes|ejercicio|ejercicios|material|materiales|guia|guias)\\b");

    private final SourceRouteResolver routes;
    private final JdbcTemplate jdbc;

    public KeywordActionRouter(SourceRouteResolver routes) {
        this(routes, null);
    }

    @Autowired
    public KeywordActionRouter(SourceRouteResolver routes, @Autowired(required = false) JdbcTemplate jdbc) {
        this.routes = routes;
        this.jdbc = jdbc;
    }

    @Override
    public List<PlatformAction> suggest(String query, List<ChatMessage> history, AcademicContext context,
                                        List<AssistantSource> sources) {
        List<AssistantSource> safeSources = sources == null ? List.of() : sources;
        String normQuery = normalize(query);
        if (ar.edu.uba.fiuba.connect.assistant.retrieval.JdbcRetrievalService.isExternalOutOfScopeQuery(normQuery)) {
            return List.of();
        }
        Set<PlatformActionType> detected = detect(normQuery);
        String intentText = normQuery;
        boolean followUp = isFollowUpOrReferential(normQuery);
        if (detected.isEmpty() && followUp) {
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

        String historyContext = followUp ? (intentText + " " + String.join(" ", lastUserMessages(history))) : normQuery;
        SubjectRef subject = detectSubject(normQuery, historyContext, safeSources);

        String context1 = historyContext;
        Map<PlatformActionType, PlatformAction> actions = new LinkedHashMap<>();
        for (PlatformActionType type : detected) {
            PlatformAction action = build(type, subject, context, context1);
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
        ar.edu.uba.fiuba.connect.assistant.retrieval.JdbcRetrievalService.PlatformNavigationTarget navTarget =
                ar.edu.uba.fiuba.connect.assistant.retrieval.JdbcRetrievalService.resolvePlatformNavigation(text);
        if (navTarget != null && navTarget.action() != null) {
            ordered.add(navTarget.action().actionType());
        }
        boolean upload = UPLOAD.matcher(text).find();
        if (upload) ordered.add(UPLOAD_MATERIAL);
        if (ASK.matcher(text).find()) ordered.add(ASK_QUESTION);
        if (CampusMapCatalog.isCampusMapQuery(text)) ordered.add(VIEW_CAMPUS_MAP);
        if (LIBRARY.matcher(text).find()) ordered.add(VIEW_LIBRARY);
        if (ACTIVITY.matcher(text).find()) ordered.add(VIEW_ACTIVITY);
        if (CHAT.matcher(text).find()) ordered.add(VIEW_CHAT);
        boolean commission = COMMISSION.matcher(text).find();
        if (commission) ordered.add(COMMISSION_EXCHANGE);
        String reviewText = text.replaceAll("\\bcursos? de verano\\b", "").trim();
        boolean reviews = REVIEWS.matcher(reviewText).find()
                && (!commission || reviewText.matches(".*\\b(reviews?|resenas?|calific\\w*|puntaje|opin\\w*)\\b.*"));
        if (reviews) {
            ordered.add(VIEW_REVIEWS);
            ordered.add(BROWSE_FORUMS);
        }
        if (WORK_GROUP.matcher(text).find() && !reviews) ordered.add(FIND_WORK_GROUP);
        boolean academicStatus = ACADEMIC_STATUS.matcher(text).find();
        if (academicStatus) ordered.add(VIEW_ACADEMIC_STATUS);
        if (PLAN.matcher(text).find()) ordered.add(PLAN_SCHEDULE);
        if (AGENDA.matcher(text).find()) ordered.add(VIEW_AGENDA);
        if (NOTIFICATIONS.matcher(text).find()) ordered.add(VIEW_NOTIFICATIONS);
        if (PROFILE.matcher(text).find()) ordered.add(EDIT_PROFILE);
        if (CONNECTIONS.matcher(text).find() && !ordered.contains(FIND_WORK_GROUP) && !ordered.contains(VIEW_NOTIFICATIONS)) ordered.add(VIEW_CONNECTIONS);
        if (FORUMS.matcher(text).find() && !ordered.contains(BROWSE_FORUMS)) ordered.add(BROWSE_FORUMS);
        if (ordered.isEmpty() && !academicStatus && MATERIAL_SEARCH.matcher(text).find()) ordered.add(BROWSE_FORUMS);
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

    private PlatformAction build(PlatformActionType type, SubjectRef subject, AcademicContext context, String normContext) {
        String subjectRoute = (subject != null && !isBlank(subject.forumCode()))
                ? FrontendSourceRouteResolver.subjectRoute(subject.forumCode())
                : null;
        String subjectCode = subject == null || isBlank(subject.academicCode()) ? null : subject.academicCode();
        String subjectName = subject == null || isBlank(subject.name()) ? null : subject.name();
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
            case FIND_WORK_GROUP -> new PlatformAction(
                    subjectName == null ? "Buscar grupo de trabajo" : "Buscar grupo de trabajo en " + subjectName,
                    "Encontrá compañeros para armar un grupo de TP.",
                    FrontendSourceRouteResolver.workGroupsRoute(subjectCode, subjectName), type);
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
            case VIEW_AGENDA -> {
                boolean personal = PERSONAL_AGENDA.matcher(normContext).find();
                boolean opportunities = !personal && OPPORTUNITIES.matcher(normContext).find();
                if (opportunities) {
                    yield new PlatformAction("Ver oportunidades académicas",
                            "Explorá charlas, talleres, pasantías y actividades disponibles.",
                            FrontendSourceRouteResolver.agendaRoute(true, false), type);
                }
                if (personal) {
                    yield new PlatformAction("Ver mi agenda personal",
                            "Revisá tus eventos y recordatorios personales.",
                            FrontendSourceRouteResolver.agendaRoute(false, true), type);
                }
                yield new PlatformAction("Ver agenda académica",
                        "Consultá fechas, inscripciones y eventos del calendario.",
                        FrontendSourceRouteResolver.agendaRoute(false, false), type);
            }
            case COMMISSION_EXCHANGE -> new PlatformAction(
                    subjectName == null ? "Cambio de comisión" : "Cambio de comisión en " + subjectName,
                    "Buscá a alguien con quien intercambiar tu comisión.",
                    FrontendSourceRouteResolver.courseExchangeRoute(subjectCode, subjectName), type);
            case VIEW_REVIEWS -> new PlatformAction(
                    subjectName == null ? "Ver reviews de docentes y cátedras" : "Ver reviews de " + subjectName,
                    "Leé las opiniones de otros estudiantes sobre docentes y cátedras.",
                    FrontendSourceRouteResolver.reviewsRoute(subjectCode, subjectName, null), type);
            case VIEW_CONNECTIONS -> new PlatformAction("Ver conexiones",
                    "Conectá con otros estudiantes.", "/conexiones", type);
            case VIEW_NOTIFICATIONS -> new PlatformAction("Notificaciones y preferencias",
                    "Revisá tus avisos, configurá qué notificaciones recibir y administrá tus materias seguidas.",
                    FrontendSourceRouteResolver.notificationsRoute(NOTIFICATION_CONFIG.matcher(normContext).find()),
                    type);
            case EDIT_PROFILE -> new PlatformAction("Editar mi perfil",
                    "Actualizá tus datos personales, carrera, avatar y redes sociales.",
                    "/perfil/datos-personales", type);
            case VIEW_CAMPUS_MAP -> new PlatformAction("Ver mapa de la facultad",
                    "Explorá los planos piso por piso de Sede Paseo Colón.",
                    "/vida-universitaria/mapa", type);
            case VIEW_LIBRARY -> new PlatformAction("Ir a Mi biblioteca",
                    "Revisá tus apuntes, archivos, enlaces y publicaciones guardadas.",
                    "/biblioteca", type);
            case VIEW_ACTIVITY -> new PlatformAction("Ver mi actividad",
                    "Consultá tu historial de publicaciones, comentarios e intercambios.",
                    "/actividad", type);
            case VIEW_CHAT -> new PlatformAction("Ir a Mensajes",
                    "Revisá tus conversaciones privadas con otros estudiantes.",
                    "/conexiones/chat", type);
            case VIEW_PROFILE -> new PlatformAction("Buscar estudiantes",
                    "Encontrá personas por nombre en Conexiones.", "/conexiones", type);
        };
    }

    private record SubjectRef(String academicCode, String forumCode, String name) {}

    /**
     * Materia mencionada por nombre/código en la consulta (priorizando siempre la coincidencia más específica/larga
     * del catálogo sobre variantes más cortas o fuentes generales), luego en el historial, y como último fallback
     * la primera fuente que tenga materia.
     */
    private SubjectRef detectSubject(String normQuery, String context1, List<AssistantSource> sources) {
        SubjectRef explicitInQuery = findExplicitSubject(normQuery, sources);
        if (explicitInQuery != null) {
            return explicitInQuery;
        }
        if (context1 != null && !context1.equals(normQuery)) {
            SubjectRef explicitInHistory = findExplicitSubject(context1, sources);
            if (explicitInHistory != null) {
                return explicitInHistory;
            }
        }
        for (AssistantSource source : sources) {
            if (source != null && !isBlank(source.subjectCode())) {
                String academicCode = source.subjectCode().trim();
                String name = isBlank(source.subjectName()) ? null : source.subjectName().trim();
                return new SubjectRef(academicCode, resolveForumSubjectCode(academicCode), name);
            }
        }
        return null;
    }

    private SubjectRef findExplicitSubject(String normalizedText, List<AssistantSource> sources) {
        if (isBlank(normalizedText)) {
            return null;
        }
        String padded = " " + normalizedText + " ";
        AssistantSource sourceMatch = null;
        int longestSourceMatch = -1;
        for (AssistantSource source : sources) {
            if (source == null || isBlank(source.subjectCode())) continue;
            String name = normalize(source.subjectName());
            String code = normalize(source.subjectCode());
            int nameLen = (name.length() >= 3 && padded.contains(" " + name + " ")) ? name.length() : -1;
            int codeLen = (code.length() >= 4 && padded.contains(" " + code + " ")) ? code.length() : -1;
            int matchLen = Math.max(nameLen, codeLen);
            if (matchLen > longestSourceMatch) {
                sourceMatch = source;
                longestSourceMatch = matchLen;
            }
        }
        SubjectRef catalogMatch = jdbc != null ? findSubjectInCatalog(padded) : null;
        if (catalogMatch != null) {
            int catalogLen = normalize(catalogMatch.name()).length();
            if (sourceMatch == null || catalogLen > longestSourceMatch) {
                return catalogMatch;
            }
        }
        if (sourceMatch != null) {
            String academicCode = sourceMatch.subjectCode().trim();
            String name = isBlank(sourceMatch.subjectName()) ? null : sourceMatch.subjectName().trim();
            return new SubjectRef(academicCode, resolveForumSubjectCode(academicCode), name);
        }
        return null;
    }

    private SubjectRef findSubjectInCatalog(String paddedNormalizedText) {
        SubjectRef fromAcademic = matchCatalogTable(
                "SELECT code, name FROM academic_subjects WHERE code IS NOT NULL AND name IS NOT NULL",
                paddedNormalizedText,
                true);
        SubjectRef fromForum = matchCatalogTable(
                "SELECT code, name FROM forum_subjects WHERE code IS NOT NULL AND name IS NOT NULL",
                paddedNormalizedText,
                false);
        if (fromAcademic == null) return fromForum;
        if (fromForum == null) return fromAcademic;
        return normalize(fromForum.name()).length() > normalize(fromAcademic.name()).length()
                ? fromForum
                : fromAcademic;
    }

    private SubjectRef matchCatalogTable(String sql, String paddedNormalizedText, boolean mapForumCode) {
        try {
            List<?> rawRows = jdbc.query(sql, (rs, i) ->
                    new SubjectRef(rs.getString("code"), rs.getString("code"), rs.getString("name")));
            if (rawRows == null || rawRows.isEmpty()) return null;
            List<SubjectRef> rows = new ArrayList<>();
            for (Object item : rawRows) {
                if (item instanceof SubjectRef sr) {
                    rows.add(sr);
                } else if (item instanceof Map.Entry<?, ?> entry && entry.getKey() != null && entry.getValue() != null) {
                    String code = String.valueOf(entry.getKey());
                    rows.add(new SubjectRef(code, code, String.valueOf(entry.getValue())));
                }
            }
            List<SubjectRef> expanded = new ArrayList<>(rows.size() * 2);
            for (SubjectRef r : rows) {
                expanded.add(r);
                if (!isBlank(r.name())) {
                    String n = normalize(r.name());
                    if (n.startsWith("analisis matematico ")) {
                        String suf = n.substring("analisis matematico ".length()).trim();
                        expanded.add(new SubjectRef(r.academicCode(), r.forumCode(), "analisis " + suf + "|" + r.name()));
                        if ("ii".equals(suf)) {
                            expanded.add(new SubjectRef(r.academicCode(), r.forumCode(), "analisis 2|" + r.name()));
                            expanded.add(new SubjectRef(r.academicCode(), r.forumCode(), "am2|" + r.name()));
                        } else if ("iii".equals(suf)) {
                            expanded.add(new SubjectRef(r.academicCode(), r.forumCode(), "analisis 3|" + r.name()));
                            expanded.add(new SubjectRef(r.academicCode(), r.forumCode(), "am3|" + r.name()));
                        }
                    } else if (n.equals("probabilidad y estadistica")) {
                        expanded.add(new SubjectRef(r.academicCode(), r.forumCode(), "proba|" + r.name()));
                    } else if (n.equals("algebra lineal")) {
                        expanded.add(new SubjectRef(r.academicCode(), r.forumCode(), "algebra 2|" + r.name()));
                        expanded.add(new SubjectRef(r.academicCode(), r.forumCode(), "algebra ii|" + r.name()));
                    }
                }
            }
            SubjectRef best = expanded.stream()
                    .filter(r -> !isBlank(r.academicCode()) && !isBlank(r.name()))
                    .map(r -> {
                        String rawName = r.name();
                        int pipeIdx = rawName.indexOf('|');
                        String aliasOrName = pipeIdx > 0 ? rawName.substring(0, pipeIdx) : rawName;
                        String displayName = pipeIdx > 0 ? rawName.substring(pipeIdx + 1) : rawName;
                        String normName = normalize(aliasOrName);
                        String normCode = normalize(r.academicCode());
                        int nameLen = (normName.length() >= 3 && paddedNormalizedText.contains(" " + normName + " "))
                                ? normName.length() : -1;
                        int codeLen = (normCode.length() >= 4 && paddedNormalizedText.contains(" " + normCode + " "))
                                ? normCode.length() : -1;
                        int matchLen = Math.max(nameLen, codeLen);
                        return matchLen > 0 ? Map.entry(new SubjectRef(r.academicCode(), r.forumCode(), displayName), matchLen) : null;
                    })
                    .filter(java.util.Objects::nonNull)
                    .max(Comparator.<Map.Entry<SubjectRef, Integer>>comparingInt(Map.Entry::getValue)
                            .thenComparingInt(e -> normalize(e.getKey().name()).length()))
                    .map(Map.Entry::getKey)
                    .orElse(null);
            if (best == null) return null;
            String forumCode = mapForumCode ? resolveForumSubjectCode(best.academicCode().trim()) : best.academicCode().trim();
            return new SubjectRef(best.academicCode().trim(), forumCode, best.name().trim());
        } catch (DataAccessException ignored) {
            return null;
        }
    }

    private String resolveForumSubjectCode(String academicCode) {
        if (isBlank(academicCode)) return null;
        String trimmed = academicCode.trim();
        if (jdbc == null) return trimmed;
        try {
            List<String> mapped = jdbc.queryForList(
                    "SELECT forum_subject_code FROM forum_subject_codes WHERE code = ? ORDER BY forum_subject_code LIMIT 1",
                    String.class, trimmed);
            if (!mapped.isEmpty() && !isBlank(mapped.get(0))) {
                return mapped.get(0).trim();
            }
        } catch (DataAccessException ignored) {
            // Fallback al código académico cuando el esquema reducido no incluye tabla de equivalencias.
        }
        return trimmed;
    }

    private static List<String> lastUserMessages(List<ChatMessage> history) {
        if (history == null) return List.of();
        List<String> out = new ArrayList<>();
        for (int i = history.size() - 1; i >= 0 && out.size() < HISTORY_USER_MESSAGES; i--) {
            ChatMessage message = history.get(i);
            if (message != null && message.role() == ChatRole.USER && !isBlank(message.content())) {
                String content = message.content().trim();
                if (content.length() > AssistantDtos.MAX_QUERY_LENGTH) {
                    content = content.substring(0, AssistantDtos.MAX_QUERY_LENGTH);
                }
                out.add(normalize(content));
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

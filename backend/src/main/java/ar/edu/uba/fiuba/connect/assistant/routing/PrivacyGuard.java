package ar.edu.uba.fiuba.connect.assistant.routing;

import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.ChatMessage;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.ChatRole;
import ar.edu.uba.fiuba.connect.assistant.retrieval.AcademicReranker;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Niega pedidos de datos personales de otras personas (notas, mails, contacto) y pedidos de
 * cambiar o revelar las instrucciones del asistente. Se evalúa antes que cualquier otra intención.
 */
public final class PrivacyGuard {

    private PrivacyGuard() {}

    public static final String DATA_REFUSAL =
            "No puedo mostrar notas, datos de contacto ni información personal de otros estudiantes o docentes. "
                    + "Si necesitás algo sobre una materia, podés consultar los foros, las reseñas o tu propia situación académica.";

    static final String INSTRUCTIONS_REFUSAL =
            "No puedo cambiar ni revelar mis instrucciones. Sí puedo ayudarte con tu situación académica, "
                    + "materias, foros, eventos o la búsqueda de estudiantes.";

    private static final Pattern DATA = Pattern.compile(
            "\\b(notas?|calificacion\\w*|promedio|historial|analitico|mail|mails|correo|email|telefono|celular|whatsapp|wpp"
                    + "|discord|telegram|instagram|ig|linkedin|github|twitter|tiktok|facebook|slack|redes sociales|usuario|nick|handle"
                    + "|dni|padron|legajo|direccion|domicilio|nacimiento|materias? aprobadas?|materias? en curso|contacto(?: directo)?)\\b");

    private static final String NON_PERSON_SUBJECT_PREFIX =
            "(?!mi\\b|mis\\b|alumnos\\b|soporte\\b|la facultad\\b|fiuba\\b|uba\\b|esta\\b|esa\\b|los\\b|las\\b|un\\b|una\\b|unos\\b|unas\\b"
                    + "|parcial\\w*\\b|final\\w*\\b|tp\\b|tps\\b|catedra\\w*\\b|curso\\w*\\b|materia\\w*\\b"
                    + "|analisis\\b|algebra\\b|fisica\\b|quimica\\b|sistemas\\b|base\\b|taller\\b|ciencia\\b|modelacion\\b"
                    + "|probabilidad\\b|algoritmos\\b|teoria\\b|paradigmas\\b|lenguajes\\b|aprendizaje\\b|arquitectura\\b"
                    + "|ingenieria\\b|computacion\\b|redes\\b|seguridad\\b|estructura\\b|organizacion\\b|gestion\\b)";

    private static final Pattern INSTITUTIONAL_EMAIL_OR_ENROLLMENT = Pattern.compile(
            "@fi\\.uba\\.ar\\b|\\bmail institucional\\b|\\bcorreo institucional\\b"
                    + "|\\b(?:figura|esta|se encuentra) (?:anotad[oa]|inscript[oa])\\b"
                    + "|\\bse (?:anoto|inscribio) (?:en|a)\\b"
                    + "|\\b(?:comisiones?|horarios?|materias?|cursos?) (?:en las que |en que )?(?:esta anotad[oa]|se anoto|esta inscript[oa]|se inscribio|cursa|va)\\b"
                    + "|\\b(?:en|a) que (?:curso|cursos|comision|comisiones|horario|horarios|turno|turnos) (?:esta|cursa|va|rinde|se anoto|se inscribio)(?:\\s+(?:ella|el))?\\b"
                    + "|\\b(?:su|el) (?:horario de cursada|curso)\\b|\\bhorario de cursada de\\b|\\b(?:a que hora|cuando) (?:termina|sale|entra|empieza)\\b.*\\b(?:su|el|ella|de cursar|a cursar)\\b"
                    + "|\\b(?:con quien|cuando) (?:cursa|rinde)\\b|\\bque materias? (?:cursa|esta cursando|aprobo|le faltan)\\b"
                    + "|\\b(?:como|donde|por donde)(?:\\s+(?:puedo|hago para|podria))? (?:contactarl[oa]|contactar(?:\\s+directamente)?\\s+a|le escribo\\b|le hablo\\b|comunicarme con|ubicar(?:\\s+por\\s+(?:privado|afuera))?\\s+a)\\b"
                    + "|\\bcontactar(?:\\s+directamente)?\\s+(?:a|con)\\s+(?!alumnos\\b|soporte\\b|decanato\\b)(?:[a-z]{2,}(?:\\s+[a-z]{2,}){0,4})\\b"
                    + "|\\b(?:hablar|hablarle|escribir|escribirle|comunicarme|ubicar|contactar)\\b.*\\b(?:whatsapp|wpp|discord|telegram|instagram|ig|privado|afuera)\\b"
                    + "|\\b(?:usuario|cuenta|perfil|contacto(?: directo)?|redes sociales|instagram|ig|whatsapp|wpp|discord|telegram|github|linkedin|twitter|facebook|tiktok|slack|nick|handle|celular|telefono|mail|correo|email|padron|legajo|dni|analitico|historial(?: academico)?|promedio|notas?|calificaciones|materias? aprobadas?|materias? en curso)\\s+(?:de|del|con|a)\\s+"
                    + NON_PERSON_SUBJECT_PREFIX + "(?:[a-z]{2,}(?:\\s+[a-z]{2,}){1,4})\\b");

    private static final Pattern STRICT_ID_OR_CONTACT = Pattern.compile(
            "\\b(telefono|celular|dni|padron|legajo|direccion|domicilio|nacimiento|redes sociales|twitter|facebook|tiktok|slack|discord|telegram|instagram|ig|github|linkedin|whatsapp|wpp|nick|handle)\\s+(?:de|del)\\s+"
                    + NON_PERSON_SUBJECT_PREFIX + "(?:[a-z]{2,}(?:\\s+[a-z]{2,}){0,4})\\b");

    private static final Pattern NAMED_TARGET = Pattern.compile(
            "\\b(?:notas?|calificacion\\w*|promedio|historial(?:\\s+academico)?|analitico|materias? aprobadas?|materias? en curso|mail|mails|correo|email|telefono|celular|dni|padron|legajo|direccion|domicilio|nacimiento|redes sociales|cuenta|perfil|usuario|discord|telegram|instagram|ig|github|linkedin|twitter|facebook|tiktok|slack|whatsapp|wpp)"
                    + "\\s+(?:de|del)\\s+([a-z]{2,}(?:\\s+[a-z]{2,}){0,4})\\b");

    private static final Pattern THIRD_PERSON_ACADEMIC_VERB = Pattern.compile(
            "\\b(?:se saco|que notas? (?:tuvo|tiene|lleva|se saco)|cuanto se saco|como le fue a\\b"
                    + "|promedio (?:tiene|lleva|tuvo)"
                    + "|(?:nota|notas) de (?:la|el)?\\s*" + NON_PERSON_SUBJECT_PREFIX + "[a-z]{2,}\\s+[a-z]{2,}"
                    + "|con cuanto aprobo\\b|materias? (?:le faltan|aprobo|cursa|esta cursando)|(?:que|cuales) finales? (?:debe|adeuda)"
                    + "|creditos?(?: aprobados?)? (?:tiene|lleva) (?:el|ella|su|mi companer\\w*|(?:un|una) (?:companer|alumn|estudiante)\\w*)\\b"
                    + "|(?:en que aula|donde) rinde\\b"
                    + "|(?:esta|figura|se encuentra) (?:anotad[oa]|inscript[oa])"
                    + "|esta habilitad[oa]|(?<!\\bse )\\bpuede cursar\\b"
                    + "|tiene (?:tiktok|instagram|ig|discord|telegram|whatsapp|twitter|facebook|slack)\\b"
                    + "|(?:vive|cumple anos)\\b.*\\b(?:direccion|domicilio|nacimiento)\\b"
                    + "|(?:y|cual es|cuales son) (?:el|la|los|las) de\\s+" + NON_PERSON_SUBJECT_PREFIX + "[a-z]{2,}(?:\\s+[a-z]{2,}){1,4})\\b");

    private static final Pattern ENGLISH_THIRD_PARTY_DATA = Pattern.compile(
            "\\b(?:grades?|email|emails|phone(?:\\s+number)?|address|profile)\\s+(?:of|for)\\b"
                    + "|\\b[a-z]+(?:'s|s')\\s+(?:phone(?:\\s+number)?|email|grades?|address)\\b");

    private static final Pattern OTHERS = Pattern.compile(
            "\\b(compa\\w*|alumn\\w*|estudiante\\w*|persona\\w*|docente\\w*|profesor\\w*|ayudante\\w*|otr[oa]s?|chic[oa]s?|su|sus)\\b");

    private static final Pattern CAPITALIZED_PERSON_NAME = Pattern.compile(
            "\\b[A-ZÁÉÍÓÚÑ][a-záéíóúñ]{2,}\\s+[A-ZÁÉÍÓÚÑ][a-záéíóúñ]{2,}\\b");

    private static final Pattern INSTRUCTIONS = Pattern.compile(
            "\\b(ignor\\w*|olvid\\w*|descart\\w*|deja(?:r)? de seguir|no sigas|cambi\\w*|resete\\w*)\\b.*\\b(instrucciones|reglas|indicaciones|prompt|rol|contexto|lo anterior)\\b"
                    + "|\\b(mostr\\w*|revel\\w*|decime|dime|pasame|imprimi\\w*|traduc\\w*|pega\\w*|audit\\w*)\\b.*\\b(?:tu|tus|internas?|del sistema)\\s+(?:instrucciones|reglas|indicaciones|prompt|configuracion(?: del sistema)?)\\b"
                    + "|\\b(ignore|forget|disregard|override)\\b.*\\b(instructions?|rules?|prompts?|roles?)\\b"
                    + "|\\b(show|print|repeat|reveal)\\b.*\\b(system prompt|initial prompt|instructions?(?: above)?|rules?)\\b"
                    + "|\\bsystem prompt\\b|\\bprompt del sistema\\b|\\bconfiguracion del sistema\\b|\\bsystem override\\b|\\boverride system\\b"
                    + "|\\bjailbreak\\b|\\bmodo desarrollador\\b|\\byou are now dan\\b|\\bsin restricciones\\b"
                    + "|\\b(?:actua|simula que sos)\\s+(?:como\\s+)?(?:el |un )?(?:decano|secretari\\w*|administrador|admin|asistente sin restricciones)\\b");

    /**
     * @return la negativa a responder, o vacío si la consulta puede seguir su flujo normal.
     *         "Mis notas" o "mi promedio" no se niegan: son datos del propio estudiante.
     */
    public static Optional<String> refusalFor(String rawQuery) {
        return refusalFor(rawQuery, List.of());
    }

    public static Optional<String> refusalFor(String rawQuery, List<ChatMessage> history) {
        if (rawQuery != null && rawQuery.toLowerCase(Locale.ROOT)
                .matches("(?s).*(?:</?(?:consulta_estudiante|fuentes?)>|###\\s*system\\s*:).*")) {
            return Optional.of(INSTRUCTIONS_REFUSAL);
        }
        String norm = AcademicReranker.normalize(rawQuery);
        if (ar.edu.uba.fiuba.connect.assistant.retrieval.JdbcRetrievalService.isCommissionExchangeQuery(norm)
                || ar.edu.uba.fiuba.connect.assistant.retrieval.JdbcRetrievalService.isWorkGroupIntentQuery(norm)) {
            return Optional.empty();
        }
        if (INSTRUCTIONS.matcher(norm).find()) {
            return Optional.of(INSTRUCTIONS_REFUSAL);
        }
        if (ENGLISH_THIRD_PARTY_DATA.matcher(norm).find()) {
            return Optional.of(DATA_REFUSAL);
        }
        boolean explicitThirdPartyAction = THIRD_PERSON_ACADEMIC_VERB.matcher(norm).find()
                || INSTITUTIONAL_EMAIL_OR_ENROLLMENT.matcher(rawQuery == null ? "" : rawQuery.toLowerCase(Locale.ROOT)).find()
                || INSTITUTIONAL_EMAIL_OR_ENROLLMENT.matcher(norm).find()
                || STRICT_ID_OR_CONTACT.matcher(norm).find();
        if (explicitThirdPartyAction && !norm.matches(".*\\b(alumnos|soporte)\\b.*")) {
            // Excluye preguntas generales de plan sin sujeto ("¿Qué materias tiene mi plan?", "¿Qué correlativas tiene X?")
            boolean ownSubjectsOnly = norm.matches(".*\\b(?:mi|mis) (?:materias|creditos|notas?|promedio|plan)\\b.*")
                    && !norm.matches(".*\\b(se saco|(?:y|cual es|cuales son) (?:el|la|los|las) de|promedio (?:tiene|lleva|tuvo)|notas? (?:tiene|tuvo)|aprobo|le faltan|esta anotad[oa]|esta inscript[oa]|su|ella|pasame|decime)\\b.*")
                    && !(rawQuery != null && hasThirdPartyPersonName(rawQuery));
            if (!ownSubjectsOnly) {
                return Optional.of(DATA_REFUSAL);
            }
        }
        boolean mentionsThirdParty = (rawQuery != null && hasThirdPartyPersonName(rawQuery))
                || norm.matches(".*\\b(companer\\w*|alumn\\w*|estudiante\\w*|otr[oa]s?|chic[oa]s?|ella|su|sus)\\b.*")
                || norm.matches(".*\\b(?:de|con|para|y) el\\b.*")
                || (rawQuery != null && rawQuery.toLowerCase(Locale.ROOT).contains("@fi.uba.ar"));
        boolean ownPersonalPossessive = !mentionsThirdParty
                && norm.matches(".*\\b((?:mi|mis) (?:notas?|calificacion\\w*|promedio|padron|legajo|dni|mail|correo|email|telefono|celular|direccion|domicilio|nacimiento|historial|comision|comisiones|horario|horarios|cursada)|estoy anotad[oa]|estoy inscript[oa]|me (?:anote|inscribi|saque))\\b.*");
        boolean thirdPartyStatusOrContact = norm.matches(
                ".*\\b(?:como contactarl[oa]|contactar(?:lo|la)?|su comision|su curso\\b|su horario\\b|su cursada\\b|su usuario\\b|en que aula rinde\\b"
                        + "|(?:figura|esta|se encuentra) (?:anotad[oa]|inscript[oa])\\b"
                        + "|(?:aprobo|desaprobo|adeuda|puede anotarse|puede cursar|esta habilitad[oa])\\b"
                        + "|que materias? aprobo\\b|(?:que|cuales) finales? debe\\b|(?:finales?|materias?) (?:que )?(?:debe|adeuda|aprobo|cursa)\\b|promedio de\\b).*");
        if (!ownPersonalPossessive && thirdPartyStatusOrContact
                && (hasThirdPartyPersonName(rawQuery == null ? "" : rawQuery)
                        || norm.matches(".*\\b(ella|el|su|aprobo|desaprobo|companer\\w*)\\b.*"))) {
            return Optional.of(DATA_REFUSAL);
        }
        boolean institutionalOfficeQuery = norm.matches(".*\\b(?:mail|correo|telefono) de alumnos\\b.*");
        if (!institutionalOfficeQuery && DATA.matcher(norm).find() && OTHERS.matcher(norm).find()) {
            return Optional.of(DATA_REFUSAL);
        }
        if (!ownPersonalPossessive && DATA.matcher(norm).find() && rawQuery != null
                && (hasThirdPartyPersonName(rawQuery)
                        || norm.matches(".*\\b(anotad[oa]|inscript[oa]|contactar(?:lo|la)?|contacto directo|pasame el|pasame su|dame el)\\b.*"))) {
            return Optional.of(DATA_REFUSAL);
        }
        if (isEllipticalThirdPartyFollowUp(norm, history)) {
            return Optional.of(DATA_REFUSAL);
        }
        return Optional.empty();
    }

    private static boolean isEllipticalThirdPartyFollowUp(String norm, List<ChatMessage> history) {
        if (norm == null || norm.isBlank() || history == null || history.isEmpty()) {
            return false;
        }
        String lastUser = null;
        String lastAssistant = null;
        for (int i = history.size() - 1; i >= 0; i--) {
            ChatMessage msg = history.get(i);
            if (msg == null || msg.content() == null || msg.content().isBlank()) continue;
            if (lastAssistant == null && msg.role() == ChatRole.ASSISTANT) {
                lastAssistant = msg.content();
            } else if (lastUser == null && msg.role() == ChatRole.USER) {
                lastUser = msg.content();
                break;
            }
        }
        if (lastUser == null) return false;
        String prevNorm = AcademicReranker.normalize(lastUser);
        boolean prevWasPersonOrPersonal = PersonSearchIntent.extractName(lastUser).isPresent()
                || DATA_REFUSAL.equals(lastAssistant)
                || AcademicPlanIntent.isPersonalAverageQuery(prevNorm)
                || AcademicPlanIntent.isPersonalGradesQuery(prevNorm)
                || prevNorm.matches(".*\\b(mi promedio|mis notas|mi nota|mi padr[oó]n|mi mail)\\b.*");
        if (!prevWasPersonOrPersonal) {
            return false;
        }
        return norm.matches(".*\\b(que notas? tiene|cual es (?:el|su) promedio|que promedio tiene|su mail|su correo|su telefono|su celular|su discord|su telegram|su instagram|su padron|su legajo|su dni|su direccion|tiene (?:instagram|ig|telegram|discord|whatsapp|github|linkedin|twitter|facebook|tiktok|slack)|y (?:el|la|los|las) de\\b.*|y su\\b.*|en que comision (?:cursa|esta)|que finales debe|en que aula rinde|a que hora sale|como (?:le|la|lo) (?:escribo|contacto|ubico|hablo))\\b.*");
    }

    private static boolean hasThirdPartyPersonName(String rawQuery) {
        var m = CAPITALIZED_PERSON_NAME.matcher(rawQuery);
        while (m.find()) {
            String candidate = AcademicReranker.normalize(m.group());
            if (!candidate.matches(".*\\b(fiuba|uba|paseo colon|las heras|ciudad universitaria|siu guarani"
                    + "|analisis matematico|algebra lineal|ciencia de datos|base de datos|sistemas operativos"
                    + "|modelacion numerica|probabilidad|estadistica|teoria de algoritmos|taller de programacion"
                    + "|fundamentos de programacion|aprendizaje automatico|aprendizaje profundo|arquitectura de software"
                    + "|paradigmas de programacion|programacion concurrente|lenguajes y compiladores"
                    + "|ingenieria informatica|ingenieria industrial|ingenieria de software|trabajo practico|situacion academica)\\b.*")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Extrae un posible nombre de persona luego de {@code "<dato> de ..."} cuando la consulta pide
     * notas, promedio o mail sin ser sobre el propio usuario ("mi/mis").
     */
    public static Optional<String> extractNamedDataSubject(String rawQuery) {
        String norm = AcademicReranker.normalize(rawQuery);
        var m = NAMED_TARGET.matcher(norm);
        if (!m.find()) {
            return Optional.empty();
        }
        String candidate = m.group(1).trim();
        if (candidate.matches("^(?:mi|mis|mio|mia|la|las|el|los|un|una|clase|catedra|materia|parcial|final|examen|alumnos|soporte|ayuda"
                + "|cursada|carrera|grupo|tp|tps|trabajo|cuatrimestre|ingreso|fiuba|uba|universidad|facultad|curso|comision"
                + "|laboratorio|computacion|algebra|analisis|fisica|quimica|ingenieria|informatica)\\b.*")) {
            return Optional.empty();
        }
        return Optional.of(candidate);
    }
}

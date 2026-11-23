package ar.edu.uba.fiuba.connect.assistant.routing;

import ar.edu.uba.fiuba.connect.assistant.retrieval.AcademicReranker;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Clasificador local de intención por similitud con frases de ejemplo (TF-IDF sobre trigramas de caracteres).
 * No usa ningún servicio externo. Solo rescata consultas que los detectores por regex no resolvieron:
 * si ninguna intención se parece lo suficiente, no devuelve nada y el asistente responde "no tengo información".
 * Cada intención corresponde a algo que hace la página; no existen intenciones "fuera de alcance".
 */
public final class IntentClassifier {

    /** Similitud mínima con el mejor ejemplo. */
    static final double MIN_SCORE = 0.40;
    /** Diferencia mínima con la segunda mejor intención (evita elegir entre dos intenciones parecidas). */
    static final double MIN_MARGIN = 0.08;

    /**
     * @param canonical frase que los detectores existentes ya resuelven
     * @param keepOriginal si la consulta nombra una materia/cátedra, se conserva el texto original junto a la frase
     */
    public record Intent(String name, String canonical, boolean keepOriginal, List<String> examples) {}

    public record Match(Intent intent, double score) {
        /** Consulta equivalente que el pipeline del asistente sabe responder. */
        public String rewrite(String originalQuery) {
            return intent.keepOriginal() ? intent.canonical() + " " + originalQuery : intent.canonical();
        }
    }

    private static final Set<String> STOPWORDS = Set.of(
            "de", "del", "la", "el", "los", "las", "un", "una", "unos", "unas", "y", "o", "a", "en", "con",
            "por", "para", "que", "se", "me", "mi", "mis", "lo", "al", "es", "hay", "ahi");

    static final List<Intent> INTENTS = List.of(
            new Intent("UPLOAD_MATERIAL", "como subo un material", false, List.of(
                    "quiero pasar mis apuntes a la plataforma",
                    "como comparto un resumen con los demas",
                    "donde cargo un pdf de un parcial",
                    "quiero aportar un final resuelto",
                    "puedo compartir ejercicios resueltos",
                    "subir mi resumen de la materia",
                    "tengo apuntes y quiero ayudar a otros",
                    "como publico mis notas de estudio",
                    "quiero dejar mis resumenes para la comunidad",
                    "puedo mandar mis resumenes para que los vean otros",
                    "tengo un pdf de un final y quiero dejarlo en la pagina",
                    "quiero pasar un apunte a la pagina")),
            new Intent("CREATE_POST", "como creo una publicacion en el foro", false, List.of(
                    "quiero hacer una pregunta en el foro",
                    "como publico una duda",
                    "donde escribo una consulta sobre una materia",
                    "quiero abrir un hilo nuevo",
                    "como le pregunto algo a la comunidad",
                    "tengo una duda y quiero preguntar a otros alumnos",
                    "como armo un post en el foro",
                    "me gustaria hacer una consulta en el foro de una materia")),
            new Intent("WORK_GROUP", "busco grupo de trabajo para el tp", true, List.of(
                    "necesito gente para hacer el tp",
                    "busco companeros para el trabajo practico",
                    "alguien quiere hacer el tp conmigo",
                    "como armo un equipo para el tp",
                    "me falta un integrante para el grupo del tp",
                    "quiero sumarme a un grupo de estudio",
                    "donde encuentro con quien hacer el trabajo practico",
                    "necesito companeros para el tp",
                    "me quede sin grupo para el tp")),
            new Intent("COMMISSION_EXCHANGE", "quiero un cambio de comision", true, List.of(
                    "quiero cambiar mi comision con otro alumno",
                    "alguien que quiera permutar turno",
                    "me superpone una comision y quiero cambiarla",
                    "como intercambio mi horario de cursada con un companero",
                    "no puedo ir a mi comision busco cambio",
                    "quiero pasarme a otra comision de la materia",
                    "se puede cambiar de turno con otro estudiante",
                    "hay forma de trocar mi comision con otro",
                    "necesito que alguien me cambie el turno")),
            new Intent("PLANNER", "como armo mi cursada en el planificador", false, List.of(
                    "quiero organizar mis horarios del cuatrimestre",
                    "armame la cursada",
                    "donde combino los horarios de las materias",
                    "como planifico mis materias",
                    "quiero armar mi horario",
                    "necesito acomodar las comisiones para que no se pisen",
                    "donde acomodo mi cursada del cuatrimestre",
                    "existe alguna combinacion de comisiones donde no se me pise ninguna clase teorica ni practica",
                    "quiero ver que comisiones no se superponen para cursar varias materias")),
            new Intent("LIBRARY", "donde veo mi biblioteca personal", false, List.of(
                    "que apuntes o hilos tengo guardados en mi biblioteca",
                    "donde veo los materiales que guarde en favoritos",
                    "quiero abrir mi biblioteca personal de apuntes",
                    "donde estan las publicaciones que guarde del foro",
                    "como veo mis apuntes y archivos guardados")),
            new Intent("ACTIVITY", "donde veo mi actividad en la plataforma", false, List.of(
                    "quiero ver las publicaciones y comentarios que hice en el foro",
                    "donde esta mi historial de actividad y aportes",
                    "cuales fueron mis posts y respuestas recientes")),
            new Intent("CHAT", "donde veo mis mensajes privados", false, List.of(
                    "quiero ver mis chats con otros alumnos",
                    "donde leo los mensajes directos que me mandaron",
                    "como hablo por chat con mis conexiones")),
            new Intent("NOTIFICATIONS", "donde configuro las notificaciones", false, List.of(
                    "quiero que me avisen cuando haya novedades",
                    "como silencio los avisos",
                    "donde veo mis notificaciones",
                    "como dejo de recibir alertas",
                    "quiero seguir una materia para enterarme de todo",
                    "no quiero que me lleguen mas avisos del foro",
                    "ya no quiero recibir mails ni avisos")),
            new Intent("ACADEMIC_HISTORY", "donde cargo mis materias aprobadas", false, List.of(
                    "quiero cargar las materias que ya aprobe",
                    "como registro lo que ya curse",
                    "donde marco las materias que aprobe",
                    "quiero actualizar mi historial de la carrera",
                    "como agrego mis materias a mi plan",
                    "necesito completar mi situacion academica")),
            new Intent("EDIT_PROFILE", "como edito mi perfil", false, List.of(
                    "quiero cambiar mis datos personales",
                    "como actualizo mi foto y mis intereses",
                    "donde modifico mi carrera",
                    "quiero completar mi perfil",
                    "como cambio mi avatar")),
            new Intent("CAMPUS_MAP", "donde veo el mapa de la facultad", false, List.of(
                    "quiero ver los planos del edificio",
                    "donde esta el mapa de la facu",
                    "como me ubico en la facultad",
                    "hay algun plano para no perderme en la sede",
                    "quiero explorar los pisos de la facultad",
                    "donde esta el plano de la facultad",
                    "hay un mapa para ubicarme en la sede")),
            new Intent("CALENDAR", "donde veo el calendario academico", false, List.of(
                    "cuando son las fechas importantes",
                    "donde veo los eventos de la facultad",
                    "hay charlas o talleres proximos",
                    "quiero ver mi agenda",
                    "que actividades hay para esta semana",
                    "hay oportunidades de pasantias o becas en la plataforma",
                    "donde veo las fechas de inscripcion")),
            new Intent("ELIGIBILITY", "que materias puedo cursar", false, List.of(
                    "que materias me convienen cursar este cuatrimestre",
                    "con lo que aprobe a que me puedo anotar",
                    "que me habilita mi historial para cursar",
                    "en que materias me puedo inscribir",
                    "cuales son las materias que me siguen en el plan",
                    "que puedo hacer despues de las materias que aprobe")),
            new Intent("REVIEWS", "opiniones y resenas de la catedra", true, List.of(
                    "que opinan los alumnos de esta catedra",
                    "es buena la catedra",
                    "como son los profesores de la materia",
                    "recomiendan esta catedra",
                    "conviene cursar con este docente",
                    "que dicen los estudiantes sobre la exigencia",
                    "que opinan de la catedra de una materia",
                    "vale la pena la catedra de este profesor")));

    private record Example(String intent, Map<String, Double> vector, double norm) {}

    private static final Map<String, Double> IDF = new HashMap<>();
    private static final double UNKNOWN_IDF;
    private static final List<Example> EXAMPLES = new ArrayList<>();

    static {
        List<String[]> raw = new ArrayList<>();
        Map<String, Integer> df = new HashMap<>();
        for (Intent intent : INTENTS) {
            List<String> phrases = new ArrayList<>(intent.examples());
            phrases.add(intent.canonical());
            for (String phrase : phrases) {
                raw.add(new String[] {intent.name(), phrase});
                for (String gram : grams(phrase).keySet()) {
                    df.merge(gram, 1, Integer::sum);
                }
            }
        }
        int n = raw.size();
        for (Map.Entry<String, Integer> e : df.entrySet()) {
            IDF.put(e.getKey(), Math.log((n + 1.0) / (e.getValue() + 1.0)) + 1.0);
        }
        UNKNOWN_IDF = Math.log(n + 1.0) + 1.0;
        for (String[] r : raw) {
            Map<String, Double> v = weigh(grams(r[1]));
            EXAMPLES.add(new Example(r[0], v, norm(v)));
        }
    }

    private IntentClassifier() {}

    public static Optional<Match> classify(String query) {
        if (query == null || query.isBlank()) {
            return Optional.empty();
        }
        Map<String, Double> q = weigh(grams(query));
        double qNorm = norm(q);
        if (qNorm == 0) {
            return Optional.empty();
        }
        Map<String, Double> best = new HashMap<>();
        for (Example ex : EXAMPLES) {
            double dot = 0;
            for (Map.Entry<String, Double> e : ex.vector().entrySet()) {
                Double w = q.get(e.getKey());
                if (w != null) {
                    dot += w * e.getValue();
                }
            }
            double sim = dot / (qNorm * ex.norm());
            best.merge(ex.intent(), sim, Math::max);
        }
        String top = null;
        double topScore = 0;
        double second = 0;
        for (Map.Entry<String, Double> e : best.entrySet()) {
            if (e.getValue() > topScore) {
                second = topScore;
                topScore = e.getValue();
                top = e.getKey();
            } else if (e.getValue() > second) {
                second = e.getValue();
            }
        }
        if (top == null || topScore < MIN_SCORE || topScore - second < MIN_MARGIN) {
            return Optional.empty();
        }
        final String winner = top;
        return INTENTS.stream().filter(i -> i.name().equals(winner)).findFirst()
                .map(i -> new Match(i, best.get(winner)));
    }

    /** Puntajes por intención (solo para calibración). */
    static Map<String, Double> scores(String query) {
        Map<String, Double> q = weigh(grams(query));
        double qNorm = norm(q);
        Map<String, Double> best = new HashMap<>();
        for (Example ex : EXAMPLES) {
            double dot = 0;
            for (Map.Entry<String, Double> e : ex.vector().entrySet()) {
                Double w = q.get(e.getKey());
                if (w != null) dot += w * e.getValue();
            }
            best.merge(ex.intent(), qNorm == 0 ? 0 : dot / (qNorm * ex.norm()), Math::max);
        }
        return best;
    }

    private static Map<String, Integer> grams(String text) {
        String norm = AcademicReranker.normalize(text);
        StringBuilder sb = new StringBuilder();
        for (String token : norm.split("\\s+")) {
            if (!token.isBlank() && !STOPWORDS.contains(token)) {
                sb.append(' ').append(token);
            }
        }
        sb.append(' ');
        String s = sb.toString();
        Map<String, Integer> out = new HashMap<>();
        for (int i = 0; i + 3 <= s.length(); i++) {
            out.merge(s.substring(i, i + 3), 1, Integer::sum);
        }
        return out;
    }

    private static Map<String, Double> weigh(Map<String, Integer> grams) {
        Map<String, Double> v = new HashMap<>();
        for (Map.Entry<String, Integer> e : grams.entrySet()) {
            double idf = IDF.getOrDefault(e.getKey(), UNKNOWN_IDF);
            v.put(e.getKey(), (1.0 + Math.log(e.getValue())) * idf);
        }
        return v;
    }

    private static double norm(Map<String, Double> v) {
        double s = 0;
        for (double x : v.values()) s += x * x;
        return Math.sqrt(s);
    }
}

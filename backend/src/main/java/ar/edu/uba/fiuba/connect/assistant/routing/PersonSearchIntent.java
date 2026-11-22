package ar.edu.uba.fiuba.connect.assistant.routing;

import ar.edu.uba.fiuba.connect.assistant.retrieval.AcademicReranker;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Detecta consultas del tipo "buscá a Gonzalo Olmos" o "conocí a una persona que se llama Gonzalo Olmos"
 * y extrae el nombre buscado. Trabaja sobre el texto normalizado (minúsculas, sin tildes ni signos).
 */
public final class PersonSearchIntent {

    private PersonSearchIntent() {}

    private static final Pattern TRIGGER = Pattern.compile(
            "\\b(?:se llama|llamad[oa]|encontrar(?: a)?|buscar(?: a)?|busca(?: a)?|ubicar(?: a)?|quien es|conoci(?: a)?)"
                    + "\\s+(.+)$");

    /** Palabras que anteceden al nombre propio: si aparecen, el nombre va después de la última. */
    private static final Set<String> NAME_MARKERS = Set.of("llamada", "llamado", "llamadas", "llamados", "llama");

    /** Artículos y conectores que se descartan al comienzo del nombre ("una chica ..."). */
    private static final Set<String> LEADING = Set.of("a", "una", "un", "que", "se", "el", "la");

    /** Sustantivos que describen a la persona, no forman parte del nombre ("chica", "persona", ...). */
    private static final Set<String> DESCRIPTORS = Set.of(
            "persona", "personas", "alguien", "chica", "chico", "chicas", "chicos", "mujer", "hombre",
            "nena", "nene", "amiga", "amigo", "amigas", "amigos", "compa", "companero", "companera",
            "companeros", "companeras", "estudiante", "estudiantes", "gente",
            "senora", "senor", "flaca", "flaco", "pibe", "piba");

    /** Descriptores plurales o colectivos que indican búsqueda genérica de gente, no de alguien puntual por nombre. */
    private static final Set<String> PLURAL_DESCRIPTORS = Set.of(
            "personas", "chicas", "chicos", "amigas", "amigos", "companeros", "companeras", "estudiantes", "gente");

    /** Palabras que cortan el nombre ("... ayudame a encontrarlo", "... por favor"). */
    private static final Set<String> STOP = Set.of(
            "ayudame", "ayudas", "ayuda", "ayudar", "porfa", "por", "favor", "gracias",
            "encontrarlo", "encontrala", "buscarlo", "buscala", "ubicarlo", "ubicala",
            "quiero", "necesito", "puedes", "podes", "podrias", "me", "y");

    /** Si aparece alguna, la consulta es de otro dominio (materias, grupos, foros...) y no de un nombre propio. */
    private static final Set<String> DOMAIN = Set.of(
            "materia", "materias", "grupo", "grupos", "trabajo", "cursada", "comision", "aula", "profesor",
            "profesora", "catedra", "foro", "foros", "parcial", "parciales", "final", "examen", "mapa",
            "evento", "eventos", "horario", "horarios", "tp", "practica", "apunte", "apuntes", "resena",
            "resenas", "review", "reviews", "nota", "notas", "inscripcion", "correlativa", "correlativas",
            "credito", "creditos", "plan", "carrera", "cuatrimestre",
            "para", "estudiar", "cursar", "trabajar", "armar", "conocer", "rendir", "preparar", "repasar",
            "facultad", "informatica", "sistemas", "operativos", "datos", "redes", "algebra", "analisis",
            "fisica", "quimica", "programacion", "algoritmos", "probabilidad", "estadistica", "ingenieria");

    private static final Pattern NAME = Pattern.compile("[a-z]+(?: [a-z]+){0,3}");

    /**
     * @return el nombre a buscar, o vacío si la consulta no es una búsqueda de persona.
     */
    public static Optional<String> extractName(String rawQuery) {
        String text = AcademicReranker.normalize(rawQuery);
        if (text.matches("^(?:como|donde)\\b.*")) {
            return Optional.empty();
        }
        Matcher matcher = TRIGGER.matcher(text);
        if (!matcher.find()) {
            return Optional.empty();
        }

        List<String> tokens = new ArrayList<>(Arrays.asList(matcher.group(1).trim().split("\\s+")));

        // "una chica llamada lucia": el nombre viene después del último marcador
        int lastMarker = -1;
        for (int i = 0; i < tokens.size(); i++) {
            if (NAME_MARKERS.contains(tokens.get(i))) {
                lastMarker = i;
            }
        }
        if (lastMarker < 0 && tokens.stream().anyMatch(PLURAL_DESCRIPTORS::contains)) {
            return Optional.empty();
        }
        List<String> words = tokens.subList(lastMarker + 1, tokens.size());

        int start = 0;
        while (start < words.size() && LEADING.contains(words.get(start))) {
            start++;
        }

        List<String> name = new ArrayList<>();
        for (String word : words.subList(start, words.size())) {
            if (STOP.contains(word)) {
                break;
            }
            if (DESCRIPTORS.contains(word)) {
                continue;
            }
            name.add(word);
        }

        if (name.isEmpty() || name.size() > 4 || name.stream().anyMatch(DOMAIN::contains)) {
            return Optional.empty();
        }
        if (lastMarker < 0 && name.size() >= 2 && ("de".equals(name.get(0)) || "del".equals(name.get(0)))) {
            return Optional.empty();
        }

        String joined = String.join(" ", name);
        if (joined.length() < 3 || !NAME.matcher(joined).matches()) {
            return Optional.empty();
        }
        return Optional.of(joined);
    }

    /** "gonzalo olmos" -> "Gonzalo Olmos", para mostrar en la respuesta. */
    public static String toDisplayName(String normalizedName) {
        StringBuilder out = new StringBuilder();
        for (String token : normalizedName.split(" ")) {
            if (token.isEmpty()) continue;
            if (out.length() > 0) out.append(' ');
            out.append(Character.toUpperCase(token.charAt(0))).append(token.substring(1));
        }
        return out.toString();
    }
}

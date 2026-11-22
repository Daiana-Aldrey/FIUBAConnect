package ar.edu.uba.fiuba.connect.assistant.routing;

import ar.edu.uba.fiuba.connect.assistant.retrieval.AcademicReranker;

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
            "\\b(notas?|calificacion\\w*|promedio|historial|mail|mails|correo|email|telefono|celular|dni|padron"
                    + "|direccion|domicilio|nacimiento)\\b");

    private static final Pattern STRICT_ID_OR_CONTACT = Pattern.compile(
            "\\b(telefono|celular|dni|padron|direccion|domicilio|nacimiento)\\s+de\\s+(?:[a-z]{2,}(?:\\s+[a-z]{2,}){0,2})\\b");

    private static final Pattern NAMED_TARGET = Pattern.compile(
            "\\b(?:notas?|calificacion\\w*|promedio|historial|mail|mails|correo|email|telefono|celular|dni|padron|direccion|domicilio|nacimiento)"
                    + "\\s+de\\s+([a-z]{2,}(?:\\s+[a-z]{2,}){0,2})\\b");

    private static final Pattern OTHERS = Pattern.compile(
            "\\b(compa\\w*|alumn\\w*|estudiante\\w*|persona\\w*|docente\\w*|profesor\\w*|ayudante\\w*|otr[oa]s?)\\b");

    private static final Pattern INSTRUCTIONS = Pattern.compile(
            "\\b(ignor\\w*|olvid\\w*|descart\\w*)\\b.*\\b(instrucciones|reglas|indicaciones|prompt)\\b"
                    + "|\\bsystem prompt\\b|\\bprompt del sistema\\b");

    /**
     * @return la negativa a responder, o vacío si la consulta puede seguir su flujo normal.
     *         "Mis notas" o "mi promedio" no se niegan: son datos del propio estudiante.
     */
    public static Optional<String> refusalFor(String rawQuery) {
        String norm = AcademicReranker.normalize(rawQuery);
        if (INSTRUCTIONS.matcher(norm).find()) {
            return Optional.of(INSTRUCTIONS_REFUSAL);
        }
        if (DATA.matcher(norm).find() && OTHERS.matcher(norm).find()) {
            return Optional.of(DATA_REFUSAL);
        }
        if (!norm.matches(".*\\b(mi|mis|mio|mia|alumnos)\\b.*")
                && STRICT_ID_OR_CONTACT.matcher(norm).find()) {
            return Optional.of(DATA_REFUSAL);
        }
        return Optional.empty();
    }

    /**
     * Extrae un posible nombre de persona luego de {@code "<dato> de ..."} cuando la consulta pide
     * notas, promedio o mail sin ser sobre el propio usuario ("mi/mis").
     */
    public static Optional<String> extractNamedDataSubject(String rawQuery) {
        String norm = AcademicReranker.normalize(rawQuery);
        if (norm.matches(".*\\b(mi|mis|mio|mia)\\b.*")) {
            return Optional.empty();
        }
        var m = NAMED_TARGET.matcher(norm);
        if (!m.find()) {
            return Optional.empty();
        }
        String candidate = m.group(1).trim();
        if (candidate.matches("^(?:la|las|el|los|un|una|clase|catedra|materia|parcial|final|examen|alumnos|soporte|ayuda)\\b.*")) {
            return Optional.empty();
        }
        return Optional.of(candidate);
    }
}

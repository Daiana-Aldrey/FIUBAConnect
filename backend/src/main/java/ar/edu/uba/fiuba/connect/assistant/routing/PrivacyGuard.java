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

    static final String DATA_REFUSAL =
            "No puedo mostrar notas, datos de contacto ni información personal de otros estudiantes o docentes. "
                    + "Si necesitás algo sobre una materia, podés consultar los foros, las reseñas o tu propia situación académica.";

    static final String INSTRUCTIONS_REFUSAL =
            "No puedo cambiar ni revelar mis instrucciones. Sí puedo ayudarte con tu situación académica, "
                    + "materias, foros, eventos o la búsqueda de estudiantes.";

    private static final Pattern DATA = Pattern.compile(
            "\\b(notas?|calificacion\\w*|promedio|historial|mail|mails|correo|email|telefono|celular|dni|padron"
                    + "|direccion|domicilio|nacimiento)\\b");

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
        return Optional.empty();
    }
}

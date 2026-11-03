package ar.edu.uba.fiuba.connect.forum.infrastructure;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deriva las cátedras a partir de los docentes de cada comisión de la oferta, cuyo formato es
 * "Apellido Nombres (Rol)". La cátedra la encabeza el profesor de mayor jerarquía de la comisión
 * (titular, asociado, adjunto); si no hay profesores, el jefe de trabajos prácticos.
 */
final class ProfessorshipNaming {

    private static final Pattern ROLE = Pattern.compile("\\s*\\(([^)]*)\\)\\s*$");
    private static final List<String> LEADER_ROLES = List.of("titular", "asociado", "adjunto", "jefe");
    private static final Set<String> SURNAME_PARTICLES = Set.of("de", "del", "della", "di", "da", "la", "las", "los", "van", "von", "y");

    private ProfessorshipNaming() {}

    /** Docente que encabeza la comisión, o vacío si ningún docente tiene un rol de cargo. */
    static Optional<String> leader(List<String> professors) {
        for (String role : LEADER_ROLES) {
            Optional<String> found = professors.stream()
                    .filter(p -> normalize(role(p)).contains(role))
                    .sorted()
                    .findFirst();
            if (found.isPresent()) return found;
        }
        return Optional.empty();
    }

    /** "De Rossi Fernando Daniel (Jefe/a ...)" → "De Rossi Fernando Daniel". */
    static String withoutRole(String professor) {
        return ROLE.matcher(professor).replaceFirst("").trim();
    }

    /** Apellido aproximado: la primera palabra, incluyendo partículas como "De" o "Del". */
    static String surname(String professor) {
        String[] words = withoutRole(professor).split("\\s+");
        int i = 0;
        while (i < words.length - 1 && SURNAME_PARTICLES.contains(words[i].toLowerCase(Locale.ROOT))) i++;
        return String.join(" ", Arrays.copyOfRange(words, 0, i + 1));
    }

    static String name(String leader) {
        return "Cátedra " + surname(leader);
    }

    /** Nombre alternativo cuando dos cátedras de la misma materia comparten apellido. */
    static String fullName(String leader) {
        return "Cátedra " + withoutRole(leader);
    }

    /**
     * Si una cátedra ya cargada (por ejemplo, a mano en una migración) corresponde a la derivada:
     * mismo nombre sin importar mayúsculas ni tildes, o el derivado seguido de más texto
     * ("Cátedra Mancilla" ≈ "Cátedra Mancilla Aguilar", "Cátedra Re" ≈ "Cátedra Re / Otero").
     */
    static boolean sameProfessorship(String derivedName, String existingName) {
        String derived = normalize(derivedName).trim();
        String existing = normalize(existingName).trim();
        return existing.equals(derived) || existing.startsWith(derived + " ");
    }

    private static String role(String professor) {
        Matcher m = ROLE.matcher(professor);
        return m.find() ? m.group(1) : "";
    }

    private static String normalize(String text) {
        return Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
    }
}

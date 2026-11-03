package ar.edu.uba.fiuba.connect.forum.infrastructure;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ProfessorshipNamingTest {

    @Test void leaderIsTheMostSeniorProfessor() {
        assertThat(ProfessorshipNaming.leader(List.of(
                "Murmis Eduardo Gabriel (Profesor/a Adjunto/a)",
                "Del Rio Garcia Federico Manuel (Ayudante 2do/a)",
                "Murmis Gustavo Marcelo (Profesor/a Asociado/a)")))
            .contains("Murmis Gustavo Marcelo (Profesor/a Asociado/a)");
        assertThat(ProfessorshipNaming.leader(List.of(
                "Macias Lucas Adrian (Profesor/a Adjunto/a)",
                "Sorichetti Patricio Anibal (Profesor/a Titular/a)")))
            .contains("Sorichetti Patricio Anibal (Profesor/a Titular/a)");
    }

    @Test void fallsBackToHeadOfPracticalWorkAndThenToNobody() {
        assertThat(ProfessorshipNaming.leader(List.of("A B (Ayudante 1ro/a)", "Peralta Nora (Jefe/a Trabajos Practicos)")))
            .contains("Peralta Nora (Jefe/a Trabajos Practicos)");
        assertThat(ProfessorshipNaming.leader(List.of("A B (Ayudante 1ro/a)"))).isEmpty();
    }

    @Test void namesUseSurnameIncludingParticles() {
        assertThat(ProfessorshipNaming.name("Zitto Miguel Eduardo (Profesor/a Adjunto/a)")).isEqualTo("Cátedra Zitto");
        assertThat(ProfessorshipNaming.name("De Rossi Fernando Daniel (Profesor/a Adjunto/a)")).isEqualTo("Cátedra De Rossi");
        assertThat(ProfessorshipNaming.fullName("Murmis Gustavo Marcelo (Profesor/a Asociado/a)")).isEqualTo("Cátedra Murmis Gustavo Marcelo");
        assertThat(ProfessorshipNaming.withoutRole("Lopez Claudia Andrea (Profesor/a Adjunto/a)")).isEqualTo("Lopez Claudia Andrea");
    }

    @Test void recognizesProfessorshipsAlreadyLoadedWithAccentsOrFullNames() {
        assertThat(ProfessorshipNaming.sameProfessorship("Cátedra Roman", "Cátedra Román")).isTrue();
        assertThat(ProfessorshipNaming.sameProfessorship("Cátedra Mancilla", "Cátedra Mancilla Aguilar")).isTrue();
        assertThat(ProfessorshipNaming.sameProfessorship("Cátedra Re", "Cátedra Re / Otero")).isTrue();
        assertThat(ProfessorshipNaming.sameProfessorship("Cátedra Alvarez", "Cátedra Álvarez Hamelin")).isTrue();
        assertThat(ProfessorshipNaming.sameProfessorship("Cátedra Re", "Cátedra Reyes")).isFalse();
        assertThat(ProfessorshipNaming.sameProfessorship("Cátedra Lopez", "Foro General · Álgebra Lineal")).isFalse();
    }
}

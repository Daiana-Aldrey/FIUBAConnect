package ar.edu.uba.fiuba.connect.academic.domain;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class AcademicProgressTest {

    @Test
    void habilitaInicial() {
        var materia = new AcademicProgress.Subject("1", "Álgebra", List.of());
        var resultado = AcademicProgress.calculate(List.of(materia), Set.of());

        assertTrue(resultado.get(0).eligible());
    }

    @Test
    void bloqueaPendientes() {
        var algebra = new AcademicProgress.Subject("1", "Álgebra", List.of());
        var avanzada = new AcademicProgress.Subject("2", "Álgebra II", List.of("1"));

        var resultado = AcademicProgress.calculate(List.of(algebra, avanzada), Set.of());

        assertFalse(resultado.get(1).eligible());
        assertFalse(resultado.get(1).prerequisites().get(0).approved());
    }

    @Test
    void habilitaCorrelativas() {
        var materias = List.of(
                new AcademicProgress.Subject("1", "Álgebra", List.of()),
                new AcademicProgress.Subject("2", "Álgebra II", List.of("1"))
        );

        var resultado = AcademicProgress.calculate(materias, Set.of("1"));

        assertTrue(resultado.get(0).approved());
        assertFalse(resultado.get(0).eligible());
        assertTrue(resultado.get(1).eligible());
    }
}

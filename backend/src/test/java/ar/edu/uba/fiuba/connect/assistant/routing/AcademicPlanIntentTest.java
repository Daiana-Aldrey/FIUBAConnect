package ar.edu.uba.fiuba.connect.assistant.routing;

import ar.edu.uba.fiuba.connect.assistant.retrieval.AcademicReranker;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.OptionalInt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AcademicPlanIntentTest {

    private static String norm(String query) {
        return AcademicReranker.normalize(query);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "¿Qué materias obligatorias me faltan del tercer cuatrimestre?| 3",
            "materias obligatorias del décimo cuatrimestre| 10",
            "qué materias obligatorias del primer cuatrimestre| 1",
            "y para el 4to cuatrimestre?| 4",
            "¿y el 4° cuatrimestre?| 4",
            "y el 7mo cuatrimestre| 7"
    })
    void detectaCuatrimestreDePlan(String query, int expected) {
        assertEquals(OptionalInt.of(expected), AcademicPlanIntent.semesterOf(norm(query)));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "¿Cuándo es la inscripción a parciales del próximo cuatrimestre?",
            "inscripción al 2do cuatrimestre",
            "cuatrimestre",
            "¿Qué materias obligatorias hay?"
    })
    void noDetectaCuatrimestreEnOtrasConsultas(String query) {
        assertFalse(AcademicPlanIntent.semesterOf(norm(query)).isPresent(), query);
    }

    @Test
    void detectaQueHabilitaUnaMateria() {
        assertTrue(AcademicPlanIntent.isEnabledBySubjectQuery(
                norm("¿Qué materias habilita tener aprobada Análisis Matemático II?")));
        assertTrue(AcademicPlanIntent.isEnabledBySubjectQuery(
                norm("qué materias requieren Álgebra Lineal")));
        assertFalse(AcademicPlanIntent.isEnabledBySubjectQuery(
                norm("¿Qué materias puedo cursar?")));
    }

    @Test
    void detectaCreditosQueFaltan() {
        assertTrue(AcademicPlanIntent.isRemainingCreditsQuery(
                norm("¿Cuántos créditos me faltan para terminar la carrera?")));
        assertFalse(AcademicPlanIntent.isRemainingCreditsQuery(
                norm("¿Cuántos créditos tengo aprobados?")));
    }

    @Test
    void nombraOrdinalesEnEspanol() {
        assertEquals("tercer", AcademicPlanIntent.ordinalLabel(3));
        assertEquals("décimo", AcademicPlanIntent.ordinalLabel(10));
    }
}

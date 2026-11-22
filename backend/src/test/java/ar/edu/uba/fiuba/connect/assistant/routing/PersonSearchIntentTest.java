package ar.edu.uba.fiuba.connect.assistant.routing;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;

class PersonSearchIntentTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "conocí a una persona que se llama Gonzalo Olmos, ayudame a encontrarlo.| gonzalo olmos",
            "ayudame a encontrar a Gonzalo Olmos| gonzalo olmos",
            "buscá a María Pérez| maria perez",
            "encontrar a Juan Pérez por favor| juan perez",
            "quién es Lucía Gómez| lucia gomez",
            "ayudame a encontrar a uan chica llamada lucia| lucia",
            "ayudame a encontrar a una chica llamada Lucía Gómez| lucia gomez",
            "buscá a una chica lucia| lucia",
            "buscá a la persona llamada Gonzalo Olmos| gonzalo olmos"
    })
    void extraeElNombreBuscado(String query, String expected) {
        Optional<String> name = PersonSearchIntent.extractName(query);
        assertTrue(name.isPresent(), "debería detectar búsqueda de persona: " + query);
        assertEquals(expected.trim(), name.get());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "¿Qué materias me faltan para terminar?",
            "buscar grupo de trabajo para el TP",
            "encontrar a un profesor de Álgebra",
            "buscar materias de tercer cuatrimestre",
            "ayudame a encontrarlo",
            "notas de mis compañeros de Taller de Programación",
            "buscar compañeros de Sistemas Operativos",
            "encontrar compañeros para estudiar",
            "¿cómo encuentro compañeros?",
            "buscar gente de Ingeniería en Informática",
            "buscá a ",
            "busca a x"
    })
    void noDetectaOtrasConsultas(String query) {
        assertFalse(PersonSearchIntent.extractName(query).isPresent(), "no debería ser búsqueda de persona: " + query);
    }

    @Test
    void capitalizaParaMostrar() {
        assertEquals("Gonzalo Olmos", PersonSearchIntent.toDisplayName("gonzalo olmos"));
    }
}

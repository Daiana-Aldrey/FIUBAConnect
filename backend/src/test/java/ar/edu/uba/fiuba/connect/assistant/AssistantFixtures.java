package ar.edu.uba.fiuba.connect.assistant;

import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.AcademicContext;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.AssistantSource;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.ChatMessage;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.ChatRole;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.EligibleSubject;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.ResourceKind;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.RetrievalResult;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.SourceType;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Datos realistas de FIUBA (Ingeniería en Informática) para los tests del asistente (HU 28). */
public final class AssistantFixtures {

    private AssistantFixtures() {}

    public static final String SO_CODE = "75.08";
    public static final String AYP2_CODE = "75.41";
    public static final String ORGA_CODE = "86.37";
    public static final String AM2_CODE = "61.03";
    public static final String BD_CODE = "75.15";
    public static final String TALLER_CODE = "75.42";

    // ------------------------------------------------------------ contextos

    public static AcademicContext alumnoCursandoSoYAyp2() {
        return new AcademicContext(1L, "INFORMATICA", "Ingeniería en Informática", "2020",
                Set.of(SO_CODE, AYP2_CODE), Set.of(ORGA_CODE, AM2_CODE),
                Set.of(SO_CODE, AYP2_CODE),
                List.of(
                        new EligibleSubject(BD_CODE, "Base de Datos", BD_CODE),
                        new EligibleSubject(TALLER_CODE, "Taller de Programación", TALLER_CODE)
                ),
                true);
    }

    public static AcademicContext alumnoSinMaterias() {
        return new AcademicContext(2L, "INFORMATICA", "Ingeniería en Informática", "2020",
                Set.of(), Set.of(), Set.of(), true);
    }

    public static AcademicContext perfilIncompleto() {
        return AcademicContext.empty(3L);
    }

    // -------------------------------------------------------------- fuentes

    public static AssistantSource materialParcialSO() {
        return new AssistantSource("101", SourceType.MATERIAL, null,
                "Parcial resuelto de Sistemas Operativos - Scheduling y semáforos",
                "Resolución del primer parcial de Sistemas Operativos con scheduling y semáforos.",
                "/foros/p/101", 0.7, SO_CODE, "Sistemas Operativos", "Ejercicio resuelto", false);
    }

    public static AssistantSource materialApunteTDA() {
        return new AssistantSource("102", SourceType.MATERIAL, null,
                "Apunte de TDA en Algoritmos y Programación II",
                "Tipos de datos abstractos: pila, cola, lista.",
                "/foros/p/102", 0.72, AYP2_CODE, "Algoritmos y Programación II", "Apunte", false);
    }

    public static AssistantSource materialResumenOrga() {
        return new AssistantSource("103", SourceType.MATERIAL, null,
                "Resumen de Organización del Computador",
                "Resumen de assembler y representación de números.",
                "/foros/p/103", 0.74, ORGA_CODE, "Organización del Computador", "Resumen", false);
    }

    public static AssistantSource consultaForo() {
        return new AssistantSource("201", SourceType.POST, null,
                "¿Cómo se resuelve el ejercicio de semáforos del parcial de SO?",
                "Estoy trabado con el ejercicio de productores y consumidores.",
                "/foros/p/201", 0.6, SO_CODE, "Sistemas Operativos", "Consulta", false);
    }

    public static AssistantSource materiaBaseDeDatos() {
        return new AssistantSource(BD_CODE, SourceType.SUBJECT, null,
                "Base de Datos", "Foro de la materia Base de Datos.",
                "/foros/m/" + BD_CODE, 0.5, BD_CODE, "Base de Datos", "Materia", false);
    }

    public static AssistantSource materiaSO() {
        return new AssistantSource(SO_CODE, SourceType.SUBJECT, null,
                "Sistemas Operativos", "Foro de la materia Sistemas Operativos.",
                "/foros/m/" + SO_CODE, 0.5, SO_CODE, "Sistemas Operativos", "Materia", false);
    }

    public static AssistantSource catedra() {
        return new AssistantSource("7", SourceType.RESOURCE, ResourceKind.PROFESSORSHIP,
                "Cátedra Wachenchauzer - Algoritmos y Programación II", "Cátedra de AyP II.",
                "/foros/c/7", 0.55, AYP2_CODE, "Algoritmos y Programación II", "Cátedra", false);
    }

    public static AssistantSource eventoAcademico() {
        return new AssistantSource("55", SourceType.RESOURCE, ResourceKind.ACADEMIC_EVENT,
                "Inicio de inscripción a exámenes finales", "Evento del calendario académico.",
                "/agenda", 0.5, null, null, "Evento académico", false);
    }

    public static AssistantSource grupoDeTrabajo() {
        return new AssistantSource("9", SourceType.RESOURCE, ResourceKind.WORK_GROUP,
                "Grupo para el TP de Base de Datos", "Buscamos dos integrantes.",
                "/conexiones/grupos-de-trabajo", 0.5, BD_CODE, "Base de Datos", "Grupo de trabajo", false);
    }

    public static AssistantSource reviewCatedra() {
        return new AssistantSource("12", SourceType.RESOURCE, ResourceKind.REVIEW,
                "Reseña cátedra Fontela - Ingeniería de Software I (5★)",
                "Calificación: 5/5★. Docentes: Carlos Fontela. Opinión: Excelente cátedra.",
                "/vida-universitaria/reviews", 0.65, "75.09", "Ingeniería de Software I", "Reseña", false);
    }

    /** Un candidato de cada tipo (CA 2). */
    public static List<AssistantSource> fuentesMixtas() {
        return List.of(materialParcialSO(), consultaForo(), materiaBaseDeDatos(), catedra(),
                eventoAcademico(), grupoDeTrabajo());
    }

    public static RetrievalResult retrieval(List<AssistantSource> sources, boolean boost) {
        return new RetrievalResult(sources, !sources.isEmpty(), boost);
    }

    public static RetrievalResult retrievalVacio() {
        return new RetrievalResult(List.of(), false, false);
    }

    // ------------------------------------------------------------- historial

    public static List<ChatMessage> historial(int n) {
        List<ChatMessage> list = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            list.add(new ChatMessage(i % 2 == 0 ? ChatRole.USER : ChatRole.ASSISTANT, "mensaje " + i));
        }
        return list;
    }
}

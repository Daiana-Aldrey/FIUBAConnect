package ar.edu.uba.fiuba.connect.scheduler.engine;

import ar.edu.uba.fiuba.connect.scheduler.domain.*;
import ar.edu.uba.fiuba.connect.scheduler.scoring.CompactScoring;
import ar.edu.uba.fiuba.connect.user.domain.Campus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class IntervalSchedulerEngineTest {

    @Test
    @DisplayName("Debe generar planes válidos podando solapamientos y priorizando el mejor score")
    void shouldGenerateValidPlansAndSortByScore() {
        // 1. Cátedras/Comisiones de prueba
        Section algoA = new Section(
                "algo-101", "75.08", "Méndez", Campus.PASEO_COLON, Modality.PRESENCIAL,
                List.of(new TimeInterval(Day.LUN, 1400, 1800))
        );

        Section algoB = new Section(
                "algo-102", "75.08", "Perez", Campus.PASEO_COLON, Modality.PRESENCIAL,
                List.of(new TimeInterval(Day.LUN, 800, 1200))
        );

        Section analisisA = new Section(
                "analisis-201", "61.03", "Gomez", Campus.PASEO_COLON, Modality.PRESENCIAL,
                List.of(new TimeInterval(Day.LUN, 1400, 1800))
        );

        Section analisisB = new Section(
                "analisis-202", "61.03", "Gomez", Campus.PASEO_COLON, Modality.PRESENCIAL,
                List.of(new TimeInterval(Day.MAR, 1400, 1800))
        );

        List<Section> availableSections = List.of(algoA, algoB, analisisA, analisisB);

        // 2. Preferencias del Usuario (Bloqueo Lunes a la mañana)
        TimeInterval blockedMorning = new TimeInterval(Day.LUN, 800, 1200);

        SchedulerPreferences preferences = new SchedulerPreferences(
                List.of(blockedMorning),
                Campus.PASEO_COLON,
                Modality.PRESENCIAL,
                Map.of("75.08", "Méndez"),
                PlanType.COMPACTO,
                2,
                SchedulerPreferences.PreferenceWeights.defaultConfig()
        );

        // 3. Ejecutamos el Engine
        IntervalSchedulerEngine engine = new IntervalSchedulerEngine();
        List<SchedulePlan> plans = engine.generatePlans(availableSections, preferences, new CompactScoring());

        // 4. Imprimir propuestas generadas por consola
        System.out.println("\n==================================================");
        System.out.println("   PROPUESTAS DE HORARIO GENERADAS (" + plans.size() + ")");
        System.out.println("==================================================");
        
        for (int i = 0; i < plans.size(); i++) {
            SchedulePlan plan = plans.get(i);
            System.out.printf("Opción #%d - Plan %s (Score: %.2f)\n", i + 1, plan.planType(), plan.score());
            System.out.printf("   • Horas semanales: %d hs | Días activos: %d días\n", plan.totalWeeklyHours(), plan.totalDays());
            System.out.println("   • Comisiones seleccionadas:");
            for (Section sec : plan.sections()) {
                System.out.printf("     - Materia: %s | Docente: %s | Sede: %s | Horario: %s\n",
                        sec.subjectCode(), sec.professor(), sec.campus(), sec.schedules());
            }
            System.out.println("--------------------------------------------------");
        }

        // 5. Validaciones
        assertNotNull(plans);
        assertFalse(plans.isEmpty());

        SchedulePlan bestPlan = plans.get(0);
        assertEquals(2, bestPlan.sections().size());

        List<String> selectedSectionIds = bestPlan.sections().stream().map(Section::id).toList();
        assertTrue(selectedSectionIds.contains("algo-101"));
        assertTrue(selectedSectionIds.contains("analisis-202"));
    }
}
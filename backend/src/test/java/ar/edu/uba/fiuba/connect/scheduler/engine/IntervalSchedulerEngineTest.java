package ar.edu.uba.fiuba.connect.scheduler.engine;

import ar.edu.uba.fiuba.connect.scheduler.domain.*;
import ar.edu.uba.fiuba.connect.scheduler.scoring.BalancedScoring;
import ar.edu.uba.fiuba.connect.scheduler.scoring.CompactScoring;
import ar.edu.uba.fiuba.connect.scheduler.scoring.FlexibleScoring;
import ar.edu.uba.fiuba.connect.user.domain.Campus;
import ar.edu.uba.fiuba.connect.user.domain.Shift;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class IntervalSchedulerEngineTest {

    @Test
    @DisplayName("Debe generar planes válidos podando solapamientos y priorizando el mejor score")
    void shouldGenerateValidPlansAndSortByScore() {
        // Comisiones de prueba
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

        // Preferencias del Usuario (Bloqueo Lunes a la mañana + Turno Tarde preferido)
        TimeInterval blockedMorning = new TimeInterval(Day.LUN, 800, 1200);

        SchedulerPreferences preferences = new SchedulerPreferences(
                List.of(blockedMorning),
                Campus.PASEO_COLON,
                Shift.TARDE, 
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

    @Test
    @DisplayName("Debe priorizar la comisión que coincide con el turno Mañana sobre la de la Noche")
    void shouldPrioritizeSectionWithPreferredShift() {
        // Cátedras de la misma materia (75.01) en diferentes turnos
        Section secManana = new Section(
                "sec-manana", "75.01", "Docente A", Campus.PASEO_COLON, Modality.PRESENCIAL,
                List.of(new TimeInterval(Day.LUN, 800, 1200)) // 08:00 a 12:00 (Mañana)
        );

        Section secNoche = new Section(
                "sec-noche", "75.01", "Docente B", Campus.PASEO_COLON, Modality.PRESENCIAL,
                List.of(new TimeInterval(Day.LUN, 1900, 2300)) // 19:00 a 23:00 (Noche)
        );

        List<Section> availableSections = List.of(secManana, secNoche);

        // Preferencia de usuario: Turno MAÑANA
        SchedulerPreferences preferences = new SchedulerPreferences(
                List.of(),                  // Sin intervalos bloqueados
                Campus.PASEO_COLON,
                Shift.MANANA,               // Turno preferido: MAÑANA
                Modality.PRESENCIAL,
                Map.of(),
                PlanType.FLEXIBLE,
                1,                          // Target: 1 materia
                SchedulerPreferences.PreferenceWeights.defaultConfig()
        );

        IntervalSchedulerEngine engine = new IntervalSchedulerEngine();
        List<SchedulePlan> plans = engine.generatePlans(availableSections, preferences, new FlexibleScoring());

        
        assertEquals(2, plans.size(), "Deberían generarse 2 alternativas posibles");

        SchedulePlan bestPlan = plans.get(0);
        SchedulePlan secondPlan = plans.get(1);

        // La primera opción debe ser la comisión del turno mañana
        assertEquals("sec-manana", bestPlan.sections().get(0).id());
        assertTrue(bestPlan.score() > secondPlan.score(), "El score del turno preferido debe ser superior");
    }

    @Test
    @DisplayName("Debe diferenciar sensiblemente Compacto, Equilibrado y Flexible en 3 materias y descartar horarios desfasados")
    void shouldDifferentiatePlanTypesAndDiscardOutOfRangeSchedulesForThreeSubjects() {
        // CB002: Mañana (LUN/MIE 09-13) o Tarde pegada a Mañana (MAR/JUE 14-18)
        Section algebraManana = new Section(
                "cb002-01a", "CB002", "Vargas", Campus.PASEO_COLON, Modality.PRESENCIAL,
                List.of(
                        new TimeInterval(Day.LUN, 900, 1100),
                        new TimeInterval(Day.LUN, 1100, 1300),
                        new TimeInterval(Day.MIE, 900, 1100),
                        new TimeInterval(Day.MIE, 1100, 1300)
                )
        );
        Section algebraTarde = new Section(
                "cb002-02a", "CB002", "Vibrentis", Campus.PASEO_COLON, Modality.PRESENCIAL,
                List.of(
                        new TimeInterval(Day.MAR, 1400, 1600),
                        new TimeInterval(Day.MAR, 1600, 1800),
                        new TimeInterval(Day.JUE, 1400, 1600),
                        new TimeInterval(Day.JUE, 1600, 1800)
                )
        );

        // CB001: Mañana centrada (MAR/JUE 09-13)
        Section analisisManana = new Section(
                "cb001-01a", "CB001", "Mancilla", Campus.PASEO_COLON, Modality.PRESENCIAL,
                List.of(
                        new TimeInterval(Day.MAR, 900, 1100),
                        new TimeInterval(Day.MAR, 1100, 1300),
                        new TimeInterval(Day.JUE, 900, 1100),
                        new TimeInterval(Day.JUE, 1100, 1300)
                )
        );

        // TB021: 19:00 (desfasada), 16:00 (MIE) y 18:00 (MAR/JUE)
        Section fundNocheTardia = new Section(
                "tb021-01", "TB021", "Guarna", Campus.PASEO_COLON, Modality.PRESENCIAL,
                List.of(new TimeInterval(Day.MAR, 1900, 2200), new TimeInterval(Day.JUE, 1900, 2200))
        );
        Section fundTardeMiercoles = new Section(
                "tb021-02", "TB021", "Azcurra", Campus.PASEO_COLON, Modality.PRESENCIAL,
                List.of(new TimeInterval(Day.MIE, 1600, 2200))
        );
        Section fundDieciocho = new Section(
                "tb021-04", "TB021", "Mendez", Campus.PASEO_COLON, Modality.PRESENCIAL,
                List.of(new TimeInterval(Day.MAR, 1800, 2100), new TimeInterval(Day.JUE, 1800, 2100))
        );

        List<Section> sections = List.of(
                algebraManana, algebraTarde, analisisManana,
                fundNocheTardia, fundTardeMiercoles, fundDieciocho
        );

        IntervalSchedulerEngine engine = new IntervalSchedulerEngine();

        SchedulerPreferences compactPrefs = new SchedulerPreferences(
                List.of(), Campus.PASEO_COLON, Shift.MANANA, Modality.PRESENCIAL,
                Map.of(), PlanType.COMPACTO, 3, SchedulerPreferences.PreferenceWeights.defaultConfig()
        );
        SchedulerPreferences balancedPrefs = new SchedulerPreferences(
                List.of(), Campus.PASEO_COLON, Shift.MANANA, Modality.PRESENCIAL,
                Map.of(), PlanType.EQUILIBRADO, 3, SchedulerPreferences.PreferenceWeights.defaultConfig()
        );
        SchedulerPreferences flexiblePrefs = new SchedulerPreferences(
                List.of(), Campus.PASEO_COLON, Shift.MANANA, Modality.PRESENCIAL,
                Map.of(), PlanType.FLEXIBLE, 3, SchedulerPreferences.PreferenceWeights.defaultConfig()
        );

        SchedulePlan bestCompact = engine.generatePlans(sections, compactPrefs, new CompactScoring()).get(0);
        SchedulePlan bestBalanced = engine.generatePlans(sections, balancedPrefs, new BalancedScoring()).get(0);
        SchedulePlan bestFlexible = engine.generatePlans(sections, flexiblePrefs, new FlexibleScoring()).get(0);

        // 1. Los 3 planes deben diferenciarse en su distribución de días (2 días vs 3 días vs 4 días)
        assertEquals(2, bestCompact.totalDays(), "Plan Compacto debe concentrar las 3 materias en 2 días");
        assertEquals(3, bestBalanced.totalDays(), "Plan Equilibrado debe distribuir las 3 materias en 3 días");
        assertEquals(4, bestFlexible.totalDays(), "Plan Flexible debe priorizar afinidad pura en 4 días");

        // 2. Ninguna Opción #1 debe elegir la comisión de las 19:00 existiendo alternativas más cercanas a la mañana
        assertFalse(bestCompact.sections().stream().anyMatch(s -> s.id().equals("tb021-01")));
        assertFalse(bestBalanced.sections().stream().anyMatch(s -> s.id().equals("tb021-01")));
        assertFalse(bestFlexible.sections().stream().anyMatch(s -> s.id().equals("tb021-01")));
    }

    @Test
    @DisplayName("En Turno Mañana debe priorizar como Opción 1 la comisión que arranca a las 07:00 sobre la de las 09:00")
    void shouldPrioritizeEarlierMorningSectionInCompactPlan() {
        Section analisisNueve = new Section(
                "cb001-01a", "CB001", "Mancilla", Campus.PASEO_COLON, Modality.PRESENCIAL,
                List.of(
                        new TimeInterval(Day.MAR, 900, 1100),
                        new TimeInterval(Day.MAR, 1100, 1300),
                        new TimeInterval(Day.JUE, 900, 1100),
                        new TimeInterval(Day.JUE, 1100, 1300)
                )
        );
        Section analisisSiete = new Section(
                "cb001-01b", "CB001", "Prelat", Campus.PASEO_COLON, Modality.PRESENCIAL,
                List.of(
                        new TimeInterval(Day.MAR, 700, 900),
                        new TimeInterval(Day.MAR, 900, 1100),
                        new TimeInterval(Day.JUE, 700, 900),
                        new TimeInterval(Day.JUE, 900, 1100)
                )
        );
        Section algebraTarde = new Section(
                "cb002-02a", "CB002", "Vibrentis", Campus.PASEO_COLON, Modality.PRESENCIAL,
                List.of(
                        new TimeInterval(Day.MAR, 1400, 1600),
                        new TimeInterval(Day.MAR, 1600, 1800),
                        new TimeInterval(Day.JUE, 1400, 1600),
                        new TimeInterval(Day.JUE, 1600, 1800)
                )
        );

        SchedulerPreferences compactPrefs = new SchedulerPreferences(
                List.of(), Campus.PASEO_COLON, Shift.MANANA, Modality.PRESENCIAL,
                Map.of(), PlanType.COMPACTO, 2, SchedulerPreferences.PreferenceWeights.defaultConfig()
        );

        IntervalSchedulerEngine engine = new IntervalSchedulerEngine();
        List<SchedulePlan> plans = engine.generatePlans(
                List.of(analisisNueve, analisisSiete, algebraTarde),
                compactPrefs,
                new CompactScoring()
        );

        assertEquals(2, plans.size());
        SchedulePlan firstPlan = plans.get(0);
        SchedulePlan secondPlan = plans.get(1);

        assertTrue(firstPlan.sections().stream().anyMatch(s -> s.id().equals("cb001-01b")),
                "La Opción #1 debe ser la comisión de 07:00 a 11:00 (cb001-01b)");
        assertTrue(secondPlan.sections().stream().anyMatch(s -> s.id().equals("cb001-01a")),
                "La Opción #2 debe ser la comisión de 09:00 a 13:00 (cb001-01a)");
        assertTrue(firstPlan.score() > secondPlan.score());
    }
}
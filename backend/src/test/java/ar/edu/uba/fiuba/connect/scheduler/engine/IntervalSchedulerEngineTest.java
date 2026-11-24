package ar.edu.uba.fiuba.connect.scheduler.engine;

import ar.edu.uba.fiuba.connect.scheduler.domain.*;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.dto.SchedulerResponse;
import ar.edu.uba.fiuba.connect.scheduler.scoring.BalancedScoring;
import ar.edu.uba.fiuba.connect.scheduler.scoring.CompactScoring;
import ar.edu.uba.fiuba.connect.scheduler.scoring.FlexibleScoring;
import ar.edu.uba.fiuba.connect.scheduler.scoring.ScoringStrategy;
import ar.edu.uba.fiuba.connect.user.domain.Campus;
import ar.edu.uba.fiuba.connect.user.domain.Shift;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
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

    @Test
    @DisplayName("generateTopPlans coincide con el top 3 de búsqueda exhaustiva en todas las estrategias")
    void generateTopPlansMatchesExhaustiveTopDistinctPlans() {
        List<Section> sections = List.of(
                new Section("s1-a", "MAT1", "Prof A", Campus.PASEO_COLON, Modality.PRESENCIAL,
                        List.of(new TimeInterval(Day.LUN, 800, 1200))),
                new Section("s1-b", "MAT1", "Prof B", Campus.LAS_HERAS, Modality.VIRTUAL,
                        List.of(new TimeInterval(Day.LUN, 800, 1200))),
                new Section("s1-c", "MAT1", "Prof C", Campus.PASEO_COLON, Modality.PRESENCIAL,
                        List.of(new TimeInterval(Day.MAR, 1400, 1800))),
                new Section("s2-a", "MAT2", "Prof D", Campus.PASEO_COLON, Modality.PRESENCIAL,
                        List.of(new TimeInterval(Day.LUN, 1400, 1800))),
                new Section("s2-b", "MAT2", "Prof E", Campus.PASEO_COLON, Modality.HIBRIDO,
                        List.of(new TimeInterval(Day.MIE, 900, 1300))),
                new Section("s3-a", "MAT3", "Prof F", Campus.PASEO_COLON, Modality.PRESENCIAL,
                        List.of(new TimeInterval(Day.JUE, 900, 1300))),
                new Section("s3-b", "MAT3", "Prof G", Campus.LAS_HERAS, Modality.PRESENCIAL,
                        List.of(new TimeInterval(Day.VIE, 1800, 2200))),
                new Section("s4-a", "MAT4", "Prof H", Campus.PASEO_COLON, Modality.PRESENCIAL,
                        List.of(new TimeInterval(Day.MAR, 900, 1300)))
        );

        IntervalSchedulerEngine engine = new IntervalSchedulerEngine();
        List<Map.Entry<PlanType, ScoringStrategy>> strategies = List.of(
                Map.entry(PlanType.COMPACTO, new CompactScoring()),
                Map.entry(PlanType.EQUILIBRADO, new BalancedScoring()),
                Map.entry(PlanType.FLEXIBLE, new FlexibleScoring())
        );

        for (var entry : strategies) {
            SchedulerPreferences prefs = new SchedulerPreferences(
                    List.of(new TimeInterval(Day.VIE, 1800, 2200)),
                    Campus.PASEO_COLON,
                    Shift.MANANA,
                    Modality.PRESENCIAL,
                    Map.of("MAT1", "Prof A"),
                    entry.getKey(),
                    3,
                    SchedulerPreferences.PreferenceWeights.defaultConfig()
            );

            List<SchedulePlan> exhaustive = SchedulerResponse.from(
                    engine.generatePlans(sections, prefs, entry.getValue()), 3
            ).plans();
            List<SchedulePlan> topPlans = engine.generateTopPlans(sections, prefs, entry.getValue(), 3).plans();

            assertEquals(exhaustive.size(), topPlans.size());
            for (int i = 0; i < exhaustive.size(); i++) {
                assertEquals(exhaustive.get(i).score(), topPlans.get(i).score(), 1e-6);
            }
        }
    }

    @Test
    @DisplayName("generateTopPlans resuelve rápido ofertas grandes con muchas materias habilitadas")
    void generateTopPlansCompletesQuicklyWithManySubjectsAndSections() {
        Day[] days = {Day.LUN, Day.MAR, Day.MIE, Day.JUE, Day.VIE, Day.SAB};
        List<Section> manySections = new ArrayList<>();
        for (int subj = 0; subj < 16; subj++) {
            String code = String.format("SUBJ-%02d", subj);
            for (int sec = 0; sec < 4; sec++) {
                Day d1 = days[(subj + sec) % days.length];
                Day d2 = days[(subj + sec + 2) % days.length];
                int start = 800 + (sec * 300);
                manySections.add(new Section(
                        code + "-" + sec,
                        code,
                        "Docente " + sec,
                        sec % 2 == 0 ? Campus.PASEO_COLON : Campus.LAS_HERAS,
                        Modality.PRESENCIAL,
                        List.of(
                                new TimeInterval(d1, start, start + 200),
                                new TimeInterval(d2, start, start + 200)
                        )
                ));
            }
        }

        SchedulerPreferences prefs = new SchedulerPreferences(
                List.of(),
                Campus.PASEO_COLON,
                Shift.MANANA,
                Modality.PRESENCIAL,
                Map.of("SUBJ-00", "Docente 0"),
                PlanType.EQUILIBRADO,
                5,
                SchedulerPreferences.PreferenceWeights.defaultConfig()
        );

        IntervalSchedulerEngine engine = new IntervalSchedulerEngine();
        long startNs = System.nanoTime();
        IntervalSchedulerEngine.TopPlansResult result =
                engine.generateTopPlans(manySections, prefs, new BalancedScoring(), 3);
        long elapsedMs = (System.nanoTime() - startNs) / 1_000_000;

        assertEquals(3, result.plans().size());
        assertTrue(elapsedMs < 1000, "La generación tardó demasiado: " + elapsedMs + " ms");
    }

    @Test
    @DisplayName("En Plan Compacto la cátedra preferida por el usuario tiene prioridad sobre materias de 1 solo día")
    void preferredProfessorWinsInCompactPlanOverSingleDaySubject() {
        Section analisisMendieta = new Section(
                "cb001-01a", "CB001", "Mancilla Aguilar/Mendieta", Campus.PASEO_COLON, Modality.PRESENCIAL,
                List.of(
                        new TimeInterval(Day.MAR, 900, 1300),
                        new TimeInterval(Day.JUE, 900, 1300)
                )
        );
        Section fundamentosAzcurra = new Section(
                "tb021-02", "TB021", "Azcurra", Campus.PASEO_COLON, Modality.PRESENCIAL,
                List.of(new TimeInterval(Day.MIE, 1600, 2200))
        );

        SchedulerPreferences prefs = new SchedulerPreferences(
                List.of(),
                Campus.PASEO_COLON,
                Shift.TARDE,
                Modality.PRESENCIAL,
                Map.of("CB001", "Mancilla Aguilar/Mendieta"),
                PlanType.COMPACTO,
                1,
                SchedulerPreferences.PreferenceWeights.defaultConfig()
        );

        IntervalSchedulerEngine engine = new IntervalSchedulerEngine();
        IntervalSchedulerEngine.TopPlansResult result = engine.generateTopPlans(
                List.of(analisisMendieta, fundamentosAzcurra),
                prefs,
                new CompactScoring(),
                3
        );

        assertFalse(result.plans().isEmpty());
        assertEquals("cb001-01a", result.plans().get(0).sections().get(0).id());
    }

    private static SchedulerPreferences requiredPrefs(List<TimeInterval> blocked, int target, List<String> required) {
        return new SchedulerPreferences(
                blocked, null, null, null, Map.of(), PlanType.COMPACTO, target,
                SchedulerPreferences.PreferenceWeights.defaultConfig(), required);
    }

    private static List<Section> requiredFixture() {
        // Dos materias de un solo día (preferidas por Compacto) y una de tres días.
        return List.of(
                new Section("a-1", "A", "Docente A", Campus.PASEO_COLON, Modality.PRESENCIAL,
                        List.of(new TimeInterval(Day.LUN, 800, 1200))),
                new Section("b-1", "B", "Docente B", Campus.PASEO_COLON, Modality.PRESENCIAL,
                        List.of(new TimeInterval(Day.LUN, 1300, 1700))),
                new Section("c-1", "C", "Docente C", Campus.PASEO_COLON, Modality.PRESENCIAL,
                        List.of(
                                new TimeInterval(Day.MAR, 800, 1000),
                                new TimeInterval(Day.JUE, 800, 1000),
                                new TimeInterval(Day.VIE, 800, 1000)))
        );
    }

    @Test
    @DisplayName("Una materia obligatoria aparece en todos los planes aunque puntúe peor")
    void requiredSubjectIsAlwaysIncluded() {
        IntervalSchedulerEngine engine = new IntervalSchedulerEngine();
        IntervalSchedulerEngine.TopPlansResult result = engine.generateTopPlans(
                requiredFixture(), requiredPrefs(List.of(), 2, List.of("C")), new CompactScoring(), 3);

        assertFalse(result.plans().isEmpty());
        for (SchedulePlan plan : result.plans()) {
            assertEquals(2, plan.sections().size());
            assertTrue(plan.sections().stream().anyMatch(section -> section.subjectCode().equals("C")));
        }
    }

    @Test
    @DisplayName("Si una materia obligatoria queda sin comisiones por los bloqueos no hay planes")
    void requiredSubjectBlockedYieldsNoPlans() {
        IntervalSchedulerEngine engine = new IntervalSchedulerEngine();
        IntervalSchedulerEngine.TopPlansResult result = engine.generateTopPlans(
                requiredFixture(),
                requiredPrefs(List.of(new TimeInterval(Day.MAR, 0, 2359)), 2, List.of("C")),
                new CompactScoring(), 3);

        assertTrue(result.plans().isEmpty());
    }

    @Test
    @DisplayName("La cantidad objetivo sube hasta cubrir todas las obligatorias")
    void targetCountGrowsToCoverRequiredSubjects() {
        IntervalSchedulerEngine engine = new IntervalSchedulerEngine();
        IntervalSchedulerEngine.TopPlansResult result = engine.generateTopPlans(
                requiredFixture(), requiredPrefs(List.of(), 1, List.of("A", "C")), new BalancedScoring(), 3);

        assertFalse(result.plans().isEmpty());
        for (SchedulePlan plan : result.plans()) {
            List<String> codes = plan.sections().stream().map(Section::subjectCode).toList();
            assertTrue(codes.containsAll(List.of("A", "C")));
            assertEquals(2, codes.size());
        }
    }
}
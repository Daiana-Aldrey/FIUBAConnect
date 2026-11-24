package ar.edu.uba.fiuba.connect.scheduler.engine;

import ar.edu.uba.fiuba.connect.scheduler.domain.Day;
import ar.edu.uba.fiuba.connect.scheduler.domain.SchedulePlan;
import ar.edu.uba.fiuba.connect.scheduler.domain.SchedulerPreferences;
import ar.edu.uba.fiuba.connect.scheduler.domain.Section;
import ar.edu.uba.fiuba.connect.scheduler.domain.TimeInterval;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.dto.SchedulerResponse;
import ar.edu.uba.fiuba.connect.scheduler.scoring.AffinityCalculator;
import ar.edu.uba.fiuba.connect.scheduler.scoring.BalancedScoring;
import ar.edu.uba.fiuba.connect.scheduler.scoring.CompactScoring;
import ar.edu.uba.fiuba.connect.scheduler.scoring.FlexibleScoring;
import ar.edu.uba.fiuba.connect.scheduler.scoring.ScoringStrategy;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class IntervalSchedulerEngine {

    private static final int DAYS_COUNT = Day.values().length;
    private static final int MAX_EXHAUSTIVE_PLANS = 10_000;
    private static final int MAX_BACKTRACK_CALLS = 300_000;
    private static final double SCORE_EPSILON = 1e-6;

    /** Resultado acotado para respuestas de API con límite de alternativas. */
    public record TopPlansResult(List<SchedulePlan> plans, int totalOptionsFound) {}

    private record PreparedSection(
            int index,
            Section section,
            double affinity,
            int[] intervalCountPerDay,
            int[] minutesPerDay
    ) {}

    private record SubjectBucket(
            String subjectCode,
            List<PreparedSection> sections,
            double maxAffinity,
            boolean required
    ) {}

    /** Genera todos los planes válidos ordenados por puntaje descendente (con cota de seguridad). */
    public List<SchedulePlan> generatePlans(
            List<Section> availableSections,
            SchedulerPreferences preferences,
            ScoringStrategy scoringStrategy
    ) {
        SearchContext ctx = prepareContext(availableSections, preferences, scoringStrategy, 0);
        if (ctx == null) {
            return List.of();
        }

        ctx.backtrack(0);
        ctx.collectedPlans.sort((p1, p2) -> Double.compare(p2.score(), p1.score()));
        return ctx.collectedPlans;
    }

    /**
     * Genera hasta {@code limit} planes óptimos con horarios distintos aplicando
     * branch-and-bound sobre la cota superior de puntaje.
     */
    public TopPlansResult generateTopPlans(
            List<Section> availableSections,
            SchedulerPreferences preferences,
            ScoringStrategy scoringStrategy,
            int limit
    ) {
        if (limit <= 0) {
            return new TopPlansResult(List.of(), 0);
        }

        SearchContext ctx = prepareContext(availableSections, preferences, scoringStrategy, limit);
        if (ctx == null) {
            return new TopPlansResult(List.of(), 0);
        }

        ctx.backtrack(0);

        List<SchedulePlan> orderedDistinct = new ArrayList<>(ctx.bestBySignature.values());
        orderedDistinct.sort((p1, p2) -> Double.compare(p2.score(), p1.score()));

        if (orderedDistinct.size() < limit && !ctx.fallbackPlans.isEmpty()) {
            ctx.fallbackPlans.sort((p1, p2) -> Double.compare(p2.score(), p1.score()));
            for (SchedulePlan candidate : ctx.fallbackPlans) {
                if (orderedDistinct.size() >= limit) {
                    break;
                }
                if (!orderedDistinct.contains(candidate)) {
                    orderedDistinct.add(candidate);
                }
            }
        }

        if (orderedDistinct.size() > limit) {
            orderedDistinct = new ArrayList<>(orderedDistinct.subList(0, limit));
        }

        return new TopPlansResult(orderedDistinct, ctx.validCount);
    }

    private SearchContext prepareContext(
            List<Section> availableSections,
            SchedulerPreferences preferences,
            ScoringStrategy scoringStrategy,
            int topLimit
    ) {
        if (availableSections == null || availableSections.isEmpty() || preferences == null) {
            return null;
        }

        List<Section> nonBlocked = availableSections.stream()
                .filter(section -> !OverlapChecker.conflictsWithBlockedIntervals(
                        section, preferences.blockedIntervals()))
                .toList();
        if (nonBlocked.isEmpty()) {
            return null;
        }

        Map<String, List<PreparedSection>> bySubject = new LinkedHashMap<>();
        List<PreparedSection> allPrepared = new ArrayList<>(nonBlocked.size());
        for (Section section : nonBlocked) {
            PreparedSection prepared = buildPreparedSection(allPrepared.size(), section, preferences);
            allPrepared.add(prepared);
            bySubject.computeIfAbsent(section.subjectCode(), ignored -> new ArrayList<>()).add(prepared);
        }

        // Toda materia obligatoria debe tener al menos una comisión que no choque con los bloqueos
        Set<String> required = new HashSet<>(preferences.requiredSubjectCodes());
        if (!bySubject.keySet().containsAll(required)) {
            return null;
        }

        int targetCount = Math.min(
                Math.max(preferences.targetSubjectCount(), required.size()),
                bySubject.size());
        if (targetCount <= 0) {
            return null;
        }

        List<SubjectBucket> buckets = new ArrayList<>(bySubject.size());
        for (Map.Entry<String, List<PreparedSection>> entry : bySubject.entrySet()) {
            List<PreparedSection> sections = entry.getValue();
            sections.sort(Comparator.comparingDouble(PreparedSection::affinity).reversed());
            buckets.add(new SubjectBucket(
                    entry.getKey(), sections, sections.get(0).affinity(), required.contains(entry.getKey())));
        }
        // Obligatorias primero y, dentro de cada grupo, por afinidad descendente. Con este orden la
        // ventana contigua de buckets que usa la cota superior sigue siendo la mejor completación posible.
        buckets.sort(Comparator.comparing((SubjectBucket bucket) -> !bucket.required())
                .thenComparing(Comparator.comparingDouble(SubjectBucket::maxAffinity).reversed()));

        boolean[][] conflictMatrix = buildConflictMatrix(allPrepared);
        boolean canUpperBound = supportsUpperBound(scoringStrategy, preferences);

        return new SearchContext(
                buckets,
                conflictMatrix,
                preferences,
                scoringStrategy,
                targetCount,
                topLimit,
                canUpperBound
        );
    }

    private static PreparedSection buildPreparedSection(
            int index,
            Section section,
            SchedulerPreferences preferences
    ) {
        int[] intervalCounts = new int[DAYS_COUNT];
        int[] minutesPerDay = new int[DAYS_COUNT];
        List<TimeInterval> schedules = section.schedules() == null ? List.of() : section.schedules();
        for (TimeInterval interval : schedules) {
            if (interval != null && interval.day() != null) {
                int dayIdx = interval.day().ordinal();
                intervalCounts[dayIdx]++;
                minutesPerDay[dayIdx] += Math.max(0, interval.getDurationInMinutes());
            }
        }
        double affinity = AffinityCalculator.calculateSectionAffinity(section, preferences);
        return new PreparedSection(index, section, affinity, intervalCounts, minutesPerDay);
    }

    private static boolean[][] buildConflictMatrix(List<PreparedSection> sections) {
        int n = sections.size();
        boolean[][] matrix = new boolean[n][n];
        for (int i = 0; i < n; i++) {
            Section a = sections.get(i).section();
            for (int j = i + 1; j < n; j++) {
                if (sectionsOverlap(a, sections.get(j).section())) {
                    matrix[i][j] = true;
                    matrix[j][i] = true;
                }
            }
        }
        return matrix;
    }

    private static boolean sectionsOverlap(Section a, Section b) {
        List<TimeInterval> schedA = a.schedules();
        List<TimeInterval> schedB = b.schedules();
        if (schedA == null || schedB == null || schedA.isEmpty() || schedB.isEmpty()) {
            return false;
        }
        for (TimeInterval ia : schedA) {
            for (TimeInterval ib : schedB) {
                if (OverlapChecker.doIntervalsOverlap(ia, ib)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean supportsUpperBound(ScoringStrategy strategy, SchedulerPreferences preferences) {
        if (!(strategy instanceof CompactScoring
                || strategy instanceof BalancedScoring
                || strategy instanceof FlexibleScoring)) {
            return false;
        }
        SchedulerPreferences.PreferenceWeights w = preferences.weights();
        return w.professorWeight() >= 0
                && w.campusWeight() >= 0
                && w.shiftWeight() >= 0
                && w.modalityWeight() >= 0;
    }

    private static final class SearchContext {
        private final List<SubjectBucket> buckets;
        private final boolean[][] conflictMatrix;
        private final SchedulerPreferences preferences;
        private final ScoringStrategy scoringStrategy;
        private final int targetCount;
        private final int topLimit;
        private final boolean canUpperBound;
        private final double[] prefixMaxAffinity;

        private final int[] chosenIndices;
        private final List<Section> currentSchedule;
        private final int[] dayIntervalCounts = new int[DAYS_COUNT];
        private final int[] dayMinutes = new int[DAYS_COUNT];

        private double currentAffinity = 0.0;
        private int activeDays = 0;
        private int backtrackCalls = 0;
        private int validCount = 0;

        private final List<SchedulePlan> collectedPlans = new ArrayList<>();
        private final Map<String, SchedulePlan> bestBySignature = new HashMap<>();
        private final List<SchedulePlan> fallbackPlans = new ArrayList<>();
        private String worstTopSignature = null;
        private double worstTopScore = Double.NEGATIVE_INFINITY;

        private SearchContext(
                List<SubjectBucket> buckets,
                boolean[][] conflictMatrix,
                SchedulerPreferences preferences,
                ScoringStrategy scoringStrategy,
                int targetCount,
                int topLimit,
                boolean canUpperBound
        ) {
            this.buckets = buckets;
            this.conflictMatrix = conflictMatrix;
            this.preferences = preferences;
            this.scoringStrategy = scoringStrategy;
            this.targetCount = targetCount;
            this.topLimit = topLimit;
            this.canUpperBound = canUpperBound;
            this.chosenIndices = new int[targetCount];
            this.currentSchedule = new ArrayList<>(targetCount);

            this.prefixMaxAffinity = new double[buckets.size() + 1];
            for (int i = 0; i < buckets.size(); i++) {
                this.prefixMaxAffinity[i + 1] = this.prefixMaxAffinity[i] + buckets.get(i).maxAffinity();
            }
        }

        private void backtrack(int subjectIndex) {
            if (backtrackCalls >= MAX_BACKTRACK_CALLS) {
                return;
            }
            if (topLimit == 0 && collectedPlans.size() >= MAX_EXHAUSTIVE_PLANS) {
                return;
            }
            backtrackCalls++;

            int depth = currentSchedule.size();
            if (depth == targetCount) {
                recordCompletedPlan();
                return;
            }

            int slotsLeft = targetCount - depth;
            if (buckets.size() - subjectIndex < slotsLeft) {
                return;
            }

            if (canPruneByUpperBound(subjectIndex, slotsLeft)) {
                return;
            }

            SubjectBucket bucket = buckets.get(subjectIndex);
            for (PreparedSection candidate : bucket.sections()) {
                if (conflictsWithChosen(candidate.index(), depth)) {
                    continue;
                }

                pushSection(candidate, depth);
                if (!canPruneByUpperBound(subjectIndex + 1, targetCount - (depth + 1))) {
                    backtrack(subjectIndex + 1);
                }
                popSection(candidate);

                if (backtrackCalls >= MAX_BACKTRACK_CALLS) {
                    return;
                }
                if (topLimit == 0 && collectedPlans.size() >= MAX_EXHAUSTIVE_PLANS) {
                    return;
                }
            }

            // Saltear materia actual (solo si no es obligatoria) si alcanzan las restantes para completar targetCount
            if (!bucket.required() && buckets.size() - (subjectIndex + 1) >= slotsLeft) {
                backtrack(subjectIndex + 1);
            }
        }

        private boolean conflictsWithChosen(int candidateIndex, int depth) {
            boolean[] row = conflictMatrix[candidateIndex];
            for (int i = 0; i < depth; i++) {
                if (row[chosenIndices[i]]) {
                    return true;
                }
            }
            return false;
        }

        private void pushSection(PreparedSection candidate, int depth) {
            chosenIndices[depth] = candidate.index();
            currentSchedule.add(candidate.section());
            currentAffinity += candidate.affinity();
            for (int d = 0; d < DAYS_COUNT; d++) {
                int count = candidate.intervalCountPerDay()[d];
                if (count > 0) {
                    if (dayIntervalCounts[d] == 0) {
                        activeDays++;
                    }
                    dayIntervalCounts[d] += count;
                    dayMinutes[d] += candidate.minutesPerDay()[d];
                }
            }
        }

        private void popSection(PreparedSection candidate) {
            currentSchedule.remove(currentSchedule.size() - 1);
            currentAffinity -= candidate.affinity();
            for (int d = 0; d < DAYS_COUNT; d++) {
                int count = candidate.intervalCountPerDay()[d];
                if (count > 0) {
                    dayIntervalCounts[d] -= count;
                    if (dayIntervalCounts[d] == 0) {
                        activeDays--;
                    }
                    dayMinutes[d] -= candidate.minutesPerDay()[d];
                }
            }
        }

        private boolean canPruneByUpperBound(int nextSubjectIndex, int slotsLeft) {
            if (!canUpperBound || topLimit <= 0 || bestBySignature.size() < topLimit) {
                return false;
            }
            int endIdx = Math.min(buckets.size(), nextSubjectIndex + slotsLeft);
            double maxRemainingAffinity = prefixMaxAffinity[endIdx] - prefixMaxAffinity[nextSubjectIndex];
            double upperBound = currentAffinity + maxRemainingAffinity - currentMinimumPenalty();
            return upperBound < worstTopScore - SCORE_EPSILON;
        }

        private double currentMinimumPenalty() {
            if (scoringStrategy instanceof CompactScoring) {
                return Math.max(0, activeDays - 1) * 140.0;
            }
            if (scoringStrategy instanceof BalancedScoring) {
                double overloadPenalty = 0.0;
                for (int d = 0; d < DAYS_COUNT; d++) {
                    if (dayMinutes[d] > 360) {
                        overloadPenalty += ((dayMinutes[d] / 60.0) - 6.0) * 15.0;
                    }
                }
                double daysPenalty = Math.max(0, activeDays - 3) * 85.0;
                return overloadPenalty + daysPenalty;
            }
            return 0.0;
        }

        private void recordCompletedPlan() {
            SchedulePlan plan = scoringStrategy.calculatePlan(new ArrayList<>(currentSchedule), preferences);
            validCount++;

            if (topLimit <= 0) {
                collectedPlans.add(plan);
                return;
            }

            String signature = SchedulerResponse.buildScheduleSignature(plan);
            SchedulePlan existing = bestBySignature.get(signature);
            if (existing != null) {
                if (plan.score() > existing.score()) {
                    if (bestBySignature.size() < topLimit) {
                        keepFallback(existing);
                    }
                    bestBySignature.put(signature, plan);
                    if (signature.equals(worstTopSignature)) {
                        recomputeWorstTop();
                    }
                } else if (bestBySignature.size() < topLimit) {
                    keepFallback(plan);
                }
                return;
            }

            if (bestBySignature.size() < topLimit) {
                bestBySignature.put(signature, plan);
                if (bestBySignature.size() == topLimit) {
                    recomputeWorstTop();
                }
                return;
            }

            if (plan.score() > worstTopScore) {
                bestBySignature.remove(worstTopSignature);
                bestBySignature.put(signature, plan);
                recomputeWorstTop();
            }
        }

        private void keepFallback(SchedulePlan plan) {
            if (fallbackPlans.size() < topLimit) {
                fallbackPlans.add(plan);
                return;
            }
            int minIdx = 0;
            for (int i = 1; i < fallbackPlans.size(); i++) {
                if (fallbackPlans.get(i).score() < fallbackPlans.get(minIdx).score()) {
                    minIdx = i;
                }
            }
            if (plan.score() > fallbackPlans.get(minIdx).score()) {
                fallbackPlans.set(minIdx, plan);
            }
        }

        private void recomputeWorstTop() {
            String minSig = null;
            double minScore = Double.POSITIVE_INFINITY;
            for (Map.Entry<String, SchedulePlan> entry : bestBySignature.entrySet()) {
                double score = entry.getValue().score();
                if (score < minScore) {
                    minScore = score;
                    minSig = entry.getKey();
                }
            }
            worstTopSignature = minSig;
            worstTopScore = minScore;
        }
    }
}
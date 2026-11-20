package ar.edu.uba.fiuba.connect.reviews;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.regex.Pattern;

public final class ReviewsData {
    private static final List<Pattern> PROFESSOR_ROLE_PRIORITY = List.of(
        Pattern.compile("\\(\\s*profesor(?:/a|a)?\\s+adjunto(?:/a|a)?\\s*\\)", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE),
        Pattern.compile("\\(\\s*profesor(?:/a|a)?\\s+asociado(?:/a|a)?\\s*\\)", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE),
        Pattern.compile("\\(\\s*profesor(?:/a|a)?\\s+titular(?:/a)?\\s*\\)", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE)
    );

    private ReviewsData() {}
    public record SubjectOption(long id, String code, String name, String career, String plan) {}
    public record SectionOption(long id, String code, Period period, List<String> professors,
                                long reviewCount, Double rating, List<Schedule> schedules) {}
    public record Period(int year, int semester) {}
    public record Schedule(String day, String start, String end, String type) {}
    public record Section(String code, Period period, String campus, List<String> professors, List<Schedule> schedules) {}
    public record Summary(long count, Double rating, Double explanations, Double workload, Double material, Double organization) {}
    public record Review(long id, long authorId, String author, Period period, int rating, String comment, boolean old, OffsetDateTime createdAt, boolean mine, Integer explanations, Integer workload, Integer material, Integer organization) {}
    public record Result(Section section, Summary summary, List<Review> reviews, List<Review> oldReviews, int page, int size, int oldAfterSemesters) {}

    /** Obtiene el apellido principal de la cátedra priorizando Adjunto/Asociado/Titular sobre auxiliares. */
    public static String leadProfessorSurname(List<String> professors) {
        if (professors == null || professors.isEmpty()) return "";
        for (Pattern role : PROFESSOR_ROLE_PRIORITY) {
            for (String prof : professors) {
                if (prof != null && role.matcher(prof).find()) {
                    String[] tokens = prof.trim().split("[\\s,]+");
                    if (tokens.length > 0 && !tokens[0].isBlank()) return tokens[0];
                }
            }
        }
        String cleaned = professors.getFirst() == null ? "" : professors.getFirst().replaceAll("\\s*\\([^)]*\\)", "").trim();
        String[] tokens = cleaned.split("[\\s,]+");
        return tokens.length > 0 ? tokens[0] : "";
    }

    /** Formato unificado para títulos de cátedra/comisión (ej: "Buchwald - Comisión 02"). */
    public static String sectionTitle(String courseCode, List<String> professors) {
        String lead = leadProfessorSurname(professors);
        return lead.isEmpty() ? "Comisión " + courseCode : lead + " - Comisión " + courseCode;
    }
}

package ar.edu.uba.fiuba.connect.reviews;

import java.time.OffsetDateTime;
import java.util.List;

public final class ReviewsData {
    private ReviewsData() {}
    public record SubjectOption(long id, String code, String name, String career, String plan) {}
    public record SectionOption(long id, String code, Period period, List<String> professors) {}
    public record Period(int year, int semester) {}
    public record Schedule(String day, String start, String end, String type) {}
    public record Section(String code, Period period, String campus, List<String> professors, List<Schedule> schedules) {}
    public record Summary(long count, Double rating, Double explanations, Double workload, Double material, Double organization) {}
    public record Review(long id, long authorId, String author, Period period, int rating, String comment, boolean old, OffsetDateTime createdAt, boolean mine, Integer explanations, Integer workload, Integer material, Integer organization) {}
    public record Result(Section section, Summary summary, List<Review> reviews, List<Review> oldReviews, int page, int size, int oldAfterSemesters) {}
}

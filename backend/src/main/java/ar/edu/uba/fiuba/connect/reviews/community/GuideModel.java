package ar.edu.uba.fiuba.connect.reviews.community;

import java.time.Instant;
import java.util.List;

public final class GuideModel {
    private GuideModel() {}
    public record Link(String label, String url) {}
    public record Block(String text, List<Link> links) {}
    public record Period(int year, int semester) {}
    public record Content(String title, String anchor, Period updatedIn, List<Block> blocks) {}
    public record Subject(String code, Content general, List<Content> chairs) {}
    public record Document(List<Subject> subjects) {}
    public record Snapshot(String status, Instant fetchedAt, Document document) {}
    public record View(String status, Instant fetchedAt, String sourceUrl, String matchStatus,
                       Content general, Content chair, List<Content> chairs) {
        public View(String status, Instant fetchedAt, String sourceUrl, String matchStatus, Content general, Content chair) {
            this(status, fetchedAt, sourceUrl, matchStatus, general, chair, List.of());
        }
    }
}

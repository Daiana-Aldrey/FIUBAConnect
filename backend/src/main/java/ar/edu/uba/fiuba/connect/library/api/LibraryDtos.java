package ar.edu.uba.fiuba.connect.library.api;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

public final class LibraryDtos {
    private LibraryDtos() {}

    public record SubjectRef(String code, String name) {}

    /** Es null si el autor eliminó la publicación. */
    public record SourcePost(Long id, String title, String subject_name) {}

    public record LibraryItemDto(
            Long id,
            String kind,
            String origin,
            String title,
            String body,
            String url,
            String file_name,
            String mime_type,
            Long size_bytes,
            SubjectRef subject,
            String material_kind,
            SourcePost source_post,
            String source_title,
            OffsetDateTime created_at,
            OffsetDateTime updated_at
    ) {}

    public record LibraryPage(
            List<LibraryItemDto> items,
            int page,
            int size,
            int total_elements,
            int total_pages,
            Map<String, Integer> counts,
            Map<String, Integer> origin_counts
    ) {}

    public record CreateItemRequest(String kind, String title, String body, String url,
                                    String subject_code, String material_kind) {}

    public record UpdateItemRequest(String title, String body, String url,
                                    String subject_code, String material_kind) {}

    public record SavedPostStatus(boolean saved, Long item_id) {}
}

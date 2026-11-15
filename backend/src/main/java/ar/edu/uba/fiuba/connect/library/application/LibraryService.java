package ar.edu.uba.fiuba.connect.library.application;

import ar.edu.uba.fiuba.connect.forum.domain.MaterialKind;
import ar.edu.uba.fiuba.connect.library.api.LibraryDtos.CreateItemRequest;
import ar.edu.uba.fiuba.connect.library.api.LibraryDtos.LibraryItemDto;
import ar.edu.uba.fiuba.connect.library.api.LibraryDtos.LibraryPage;
import ar.edu.uba.fiuba.connect.library.api.LibraryDtos.SavedPostStatus;
import ar.edu.uba.fiuba.connect.library.api.LibraryDtos.SourcePost;
import ar.edu.uba.fiuba.connect.library.api.LibraryDtos.SubjectRef;
import ar.edu.uba.fiuba.connect.library.api.LibraryDtos.UpdateItemRequest;
import ar.edu.uba.fiuba.connect.library.domain.LibraryItemKind;
import ar.edu.uba.fiuba.connect.library.domain.LibraryItemOrigin;
import ar.edu.uba.fiuba.connect.storage.ImageOptimizerService;
import ar.edu.uba.fiuba.connect.storage.StorageService;
import ar.edu.uba.fiuba.connect.user.api.ProfileDtos.ValidationError;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Un elemento ajeno responde 404, igual que uno inexistente, para no revelar que existe. */
@Service
public class LibraryService {

    private static final Logger log = LoggerFactory.getLogger(LibraryService.class);

    static final int TITLE_MAX = 200;
    static final int BODY_MAX = 4000;
    static final int URL_MAX = 500;
    private static final int PAGE_SIZE_MAX = 60;

    private static final Set<String> IMAGE_TYPES = Set.of("image/jpeg", "image/png", "image/webp");

    /** El MIME se toma de la extensión, nunca del header que manda el cliente. */
    private static final Map<String, String> DOCUMENT_TYPES = Map.of(
            "pdf", "application/pdf",
            "doc", "application/msword",
            "docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "ppt", "application/vnd.ms-powerpoint",
            "pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "xls", "application/vnd.ms-excel",
            "xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "txt", "text/plain",
            "zip", "application/zip"
    );

    private static final String SELECT_ITEM = """
            SELECT li.id, li.kind, li.origin, li.title, li.body, li.url, li.file_name, li.mime_type, li.size_bytes,
                   li.subject_code, fs.name AS subject_name, li.material_kind,
                   li.source_post_id, li.source_title, p.title AS post_title, ps.name AS post_subject_name,
                   li.created_at, li.updated_at
            FROM library_items li
            LEFT JOIN forum_subjects fs ON fs.code = li.subject_code
            LEFT JOIN posts p ON p.id = li.source_post_id
            LEFT JOIN forum_subjects ps ON ps.code = p.subject_code
            """;

    private static final RowMapper<LibraryItemDto> ITEM_MAPPER = (rs, rowNum) -> {
        String subjectCode = rs.getString("subject_code");
        long sourcePostId = rs.getLong("source_post_id");
        boolean hasSource = !rs.wasNull();
        long size = rs.getLong("size_bytes");
        Long sizeBytes = rs.wasNull() ? null : size;
        return new LibraryItemDto(
                rs.getLong("id"),
                rs.getString("kind"),
                rs.getString("origin"),
                rs.getString("title"),
                rs.getString("body"),
                rs.getString("url"),
                rs.getString("file_name"),
                rs.getString("mime_type"),
                sizeBytes,
                subjectCode != null ? new SubjectRef(subjectCode, rs.getString("subject_name")) : null,
                rs.getString("material_kind"),
                hasSource ? new SourcePost(sourcePostId, rs.getString("post_title"), rs.getString("post_subject_name")) : null,
                rs.getString("source_title"),
                rs.getObject("created_at", OffsetDateTime.class),
                rs.getObject("updated_at", OffsetDateTime.class)
        );
    };

    public record StoredFile(String path, String fileName, String mimeType) {}

    private final JdbcTemplate db;
    private final StorageService storage;
    private final ImageOptimizerService images;

    public LibraryService(JdbcTemplate db, StorageService storage, ImageOptimizerService images) {
        this.db = db;
        this.storage = storage;
        this.images = images;
    }


    public LibraryPage list(Long ownerId, String q, String origin, String kind, String subjectCode,
                            String materialKind, String sort, int page, int size) {
        if (page < 0) page = 0;
        if (size <= 0 || size > PAGE_SIZE_MAX) size = 24;

        StringBuilder where = new StringBuilder(" WHERE li.owner_id = ?");
        List<Object> args = new ArrayList<>(List.of(ownerId));
        if (q != null && !q.isBlank()) {
            String pattern = "%" + escapeLike(q.trim()) + "%";
            where.append(" AND (li.title ILIKE ? OR li.body ILIKE ? OR li.url ILIKE ? OR li.source_title ILIKE ?)");
            args.addAll(List.of(pattern, pattern, pattern, pattern));
        }
        if (origin != null && !origin.isBlank()) {
            where.append(" AND li.origin = ?");
            args.add(parseOrigin(origin).name());
        }
        if (kind != null && !kind.isBlank()) {
            where.append(" AND li.kind = ?");
            args.add(parseKind(kind).name());
        }
        if (subjectCode != null && !subjectCode.isBlank()) {
            where.append(" AND li.subject_code = ?");
            args.add(subjectCode);
        }
        if (materialKind != null && !materialKind.isBlank()) {
            where.append(" AND li.material_kind = ?");
            args.add(parseMaterialKind(materialKind));
        }

        String orderBy = switch (sort == null ? "recent" : sort) {
            case "old" -> " ORDER BY li.created_at ASC, li.id ASC";
            case "az" -> " ORDER BY lower(li.title) ASC, li.id DESC";
            default -> " ORDER BY li.created_at DESC, li.id DESC";
        };

        Integer total = db.queryForObject(
                "SELECT COUNT(*) FROM library_items li" + where, Integer.class, args.toArray());

        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(size);
        pageArgs.add(page * size);
        List<LibraryItemDto> items = db.query(
                SELECT_ITEM + where + orderBy + " LIMIT ? OFFSET ?", ITEM_MAPPER, pageArgs.toArray());

        Map<String, Integer> counts = new LinkedHashMap<>();
        Arrays.stream(LibraryItemKind.values()).forEach(k -> counts.put(k.name(), 0));
        Map<String, Integer> originCounts = new LinkedHashMap<>();
        Arrays.stream(LibraryItemOrigin.values()).forEach(o -> originCounts.put(o.name(), 0));
        db.query("SELECT kind, origin, COUNT(*) AS n FROM library_items WHERE owner_id = ? GROUP BY kind, origin",
                rs -> {
                    counts.merge(rs.getString("kind"), rs.getInt("n"), Integer::sum);
                    originCounts.merge(rs.getString("origin"), rs.getInt("n"), Integer::sum);
                }, ownerId);

        int totalElements = total == null ? 0 : total;
        int totalPages = (int) Math.ceil((double) totalElements / size);
        return new LibraryPage(items, page, size, totalElements, totalPages, counts, originCounts);
    }

    public LibraryItemDto get(Long ownerId, Long itemId) {
        return db.query(SELECT_ITEM + " WHERE li.id = ? AND li.owner_id = ?", ITEM_MAPPER, itemId, ownerId)
                .stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Elemento no encontrado"));
    }

    public StoredFile file(Long ownerId, Long itemId) {
        return db.query(
                "SELECT file_path, file_name, mime_type FROM library_items WHERE id = ? AND owner_id = ? AND file_path IS NOT NULL",
                (rs, n) -> new StoredFile(rs.getString("file_path"), rs.getString("file_name"), rs.getString("mime_type")),
                itemId, ownerId
        ).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Archivo no encontrado"));
    }


    @Transactional
    public LibraryItemDto create(Long ownerId, CreateItemRequest req) {
        LibraryItemKind kind = parseKind(req.kind());
        if (kind != LibraryItemKind.NOTE && kind != LibraryItemKind.LINK) {
            throw new LibraryValidationException("kind", "Las imágenes y documentos se suben como archivo");
        }
        List<ValidationError> errors = new ArrayList<>();
        String title = validateTitle(req.title(), errors);
        String body = validateBody(req.body(), kind == LibraryItemKind.NOTE, errors);
        String url = kind == LibraryItemKind.LINK ? validateUrl(req.url(), errors) : null;
        String subject = validateSubject(req.subject_code(), errors);
        String material = validateMaterialKind(req.material_kind(), errors);
        if (!errors.isEmpty()) throw new LibraryValidationException(errors);

        Long id = db.queryForObject("""
                INSERT INTO library_items (owner_id, origin, kind, title, body, url, subject_code, material_kind)
                VALUES (?, 'OWN', ?, ?, ?, ?, ?, ?) RETURNING id
                """, Long.class, ownerId, kind.name(), title, body, url, subject, material);
        return get(ownerId, id);
    }


    @Transactional
    public LibraryItemDto upload(Long ownerId, MultipartFile file, String title, String body,
                                 String subjectCode, String materialKind) {
        if (file == null || file.isEmpty()) {
            throw new LibraryValidationException("file", "Elegí un archivo para subir");
        }
        String originalName = file.getOriginalFilename() == null ? "archivo" : file.getOriginalFilename();
        String extension = extensionOf(originalName);
        String declaredType = file.getContentType() == null ? "" : file.getContentType().toLowerCase(Locale.ROOT);

        List<ValidationError> errors = new ArrayList<>();
        String finalTitle = validateTitle(title == null || title.isBlank() ? stripExtension(originalName) : title, errors);
        String finalBody = validateBody(body, false, errors);
        String subject = validateSubject(subjectCode, errors);
        String material = validateMaterialKind(materialKind, errors);

        LibraryItemKind kind;
        if (IMAGE_TYPES.contains(declaredType)) {
            kind = LibraryItemKind.IMAGE;
        } else if (DOCUMENT_TYPES.containsKey(extension)) {
            kind = LibraryItemKind.DOCUMENT;
        } else {
            kind = null;
            errors.add(new ValidationError("file", "Formato no permitido. Usá JPG, PNG, WEBP, PDF, Word, PowerPoint, Excel, TXT o ZIP"));
        }
        if (!errors.isEmpty()) throw new LibraryValidationException(errors);

        String key;
        String mimeType;
        long sizeBytes;
        try {
            if (kind == LibraryItemKind.IMAGE) {
                ImageOptimizerService.ProcessedFile processed = images.processPostFile(file);
                key = "library/" + ownerId + "/" + UUID.randomUUID() + "." + processed.extension();
                mimeType = processed.contentType();
                sizeBytes = processed.sizeBytes();
                storage.uploadFile(key, processed.inputStream(), sizeBytes, mimeType);
            } else {
                key = "library/" + ownerId + "/" + UUID.randomUUID() + "." + extension;
                mimeType = DOCUMENT_TYPES.get(extension);
                sizeBytes = file.getSize();
                storage.uploadFile(key, file.getInputStream(), sizeBytes, mimeType);
            }
        } catch (IOException e) {
            throw new LibraryValidationException("file", "No se pudo leer el archivo. Verificá que no esté dañado");
        }

        try {
            Long id = db.queryForObject("""
                    INSERT INTO library_items (owner_id, origin, kind, title, body, file_path, file_name, mime_type, size_bytes,
                                               subject_code, material_kind)
                    VALUES (?, 'OWN', ?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id
                    """, Long.class, ownerId, kind.name(), finalTitle, finalBody, key,
                    truncate(originalName, 255), mimeType, sizeBytes, subject, material);
            return get(ownerId, id);
        } catch (RuntimeException e) {
            deleteStoredFile(key);
            throw e;
        }
    }


    @Transactional
    public LibraryItemDto update(Long ownerId, Long itemId, UpdateItemRequest req) {
        LibraryItemDto current = get(ownerId, itemId);
        LibraryItemKind kind = LibraryItemKind.valueOf(current.kind());

        List<ValidationError> errors = new ArrayList<>();
        String title = validateTitle(req.title(), errors);
        String subject = validateSubject(req.subject_code(), errors);
        String material = validateMaterialKind(req.material_kind(), errors);

        if (LibraryItemOrigin.COMMUNITY.name().equals(current.origin())) {
            if (!errors.isEmpty()) throw new LibraryValidationException(errors);
            db.update("""
                    UPDATE library_items SET title = ?, subject_code = ?, material_kind = ?, updated_at = now()
                    WHERE id = ? AND owner_id = ?
                    """, title, subject, material, itemId, ownerId);
            return get(ownerId, itemId);
        }

        String body = validateBody(req.body(), kind == LibraryItemKind.NOTE, errors);
        String url = kind == LibraryItemKind.LINK ? validateUrl(req.url(), errors) : null;
        if (!errors.isEmpty()) throw new LibraryValidationException(errors);

        db.update("""
                UPDATE library_items SET title = ?, body = ?, url = ?, subject_code = ?, material_kind = ?, updated_at = now()
                WHERE id = ? AND owner_id = ?
                """, title, body, url, subject, material, itemId, ownerId);
        return get(ownerId, itemId);
    }

    @Transactional
    public void delete(Long ownerId, Long itemId) {
        var rows = db.queryForList(
                "SELECT origin, file_path FROM library_items WHERE id = ? AND owner_id = ?", itemId, ownerId);
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Elemento no encontrado");
        }
        String origin = (String) rows.get(0).get("origin");
        String filePath = (String) rows.get(0).get("file_path");

        db.update("DELETE FROM library_items WHERE id = ? AND owner_id = ?", itemId, ownerId);

        boolean ownUpload = LibraryItemOrigin.OWN.name().equals(origin);
        if (ownUpload && filePath != null && filePath.startsWith("library/" + ownerId + "/")) {
            deleteStoredFile(filePath);
        }
    }


    @Transactional
    public LibraryItemDto savePost(Long ownerId, Long postId) {
        var posts = db.queryForList("SELECT title, subject_code, material_kind FROM posts WHERE id = ?", postId);
        if (posts.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Publicación no encontrada");
        }
        Map<String, Object> post = posts.get(0);
        String title = truncate((String) post.get("title"), TITLE_MAX);
        String material = knownMaterialKind((String) post.get("material_kind"));

        // Se copia el primer link para no perderlo si el autor borra el post
        List<String> links = db.queryForList(
                "SELECT url FROM post_links WHERE post_id = ? ORDER BY id LIMIT 1", String.class, postId);
        String kind = db.queryForObject("""
                SELECT CASE
                    WHEN EXISTS (SELECT 1 FROM post_files WHERE post_id = ? AND mime_type LIKE 'image/%') THEN 'IMAGE'
                    WHEN EXISTS (SELECT 1 FROM post_files WHERE post_id = ?) THEN 'DOCUMENT'
                    WHEN ? THEN 'LINK'
                    ELSE 'NOTE'
                END
                """, String.class, postId, postId, !links.isEmpty());
        String url = LibraryItemKind.LINK.name().equals(kind) ? truncate(links.get(0), URL_MAX) : null;

        db.update("""
                INSERT INTO library_items (owner_id, origin, kind, title, url, subject_code, material_kind,
                                           source_post_id, source_title)
                VALUES (?, 'COMMUNITY', ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT ON CONSTRAINT library_items_owner_post_unique DO NOTHING
                """, ownerId, kind, title, url, post.get("subject_code"), material, postId, title);

        Long id = db.queryForObject(
                "SELECT id FROM library_items WHERE owner_id = ? AND source_post_id = ?", Long.class, ownerId, postId);
        return get(ownerId, id);
    }

    @Transactional
    public void unsavePost(Long ownerId, Long postId) {
        db.update("DELETE FROM library_items WHERE owner_id = ? AND source_post_id = ? AND origin = 'COMMUNITY'", ownerId, postId);
    }

    public SavedPostStatus savedStatus(Long ownerId, Long postId) {
        List<Long> ids = db.queryForList(
                "SELECT id FROM library_items WHERE owner_id = ? AND source_post_id = ?", Long.class, ownerId, postId);
        return ids.isEmpty() ? new SavedPostStatus(false, null) : new SavedPostStatus(true, ids.get(0));
    }


    private String validateTitle(String title, List<ValidationError> errors) {
        String t = title == null ? "" : title.trim();
        if (t.isEmpty()) errors.add(new ValidationError("title", "El título es obligatorio"));
        else if (t.length() > TITLE_MAX) errors.add(new ValidationError("title", "El título no puede superar " + TITLE_MAX + " caracteres"));
        return t;
    }

    private String validateBody(String body, boolean required, List<ValidationError> errors) {
        String b = body == null ? "" : body.trim();
        if (required && b.isEmpty()) errors.add(new ValidationError("body", "La nota no puede estar vacía"));
        else if (b.length() > BODY_MAX) errors.add(new ValidationError("body", "El contenido no puede superar " + BODY_MAX + " caracteres"));
        return b.isEmpty() ? null : b;
    }

    private String validateUrl(String url, List<ValidationError> errors) {
        String u = url == null ? "" : url.trim();
        if (u.isEmpty()) {
            errors.add(new ValidationError("url", "El enlace es obligatorio"));
            return null;
        }
        if (!u.matches("(?i)^https?://.*")) u = "https://" + u;
        if (u.length() > URL_MAX) errors.add(new ValidationError("url", "El enlace no puede superar " + URL_MAX + " caracteres"));
        else if (!u.matches("(?i)^https?://[^\\s/$.?#][^\\s]*$")) errors.add(new ValidationError("url", "El enlace no es válido"));
        return u;
    }

    private String validateSubject(String subjectCode, List<ValidationError> errors) {
        if (subjectCode == null || subjectCode.isBlank()) return null;
        Integer exists = db.queryForObject("SELECT COUNT(*) FROM forum_subjects WHERE code = ?", Integer.class, subjectCode);
        if (exists == null || exists == 0) {
            errors.add(new ValidationError("subject_code", "La materia no existe"));
            return null;
        }
        return subjectCode;
    }

    private String validateMaterialKind(String materialKind, List<ValidationError> errors) {
        if (materialKind == null || materialKind.isBlank()) return null;
        String known = knownMaterialKind(materialKind);
        if (known == null) errors.add(new ValidationError("material_kind", "La clasificación no es válida"));
        return known;
    }

    private String parseMaterialKind(String materialKind) {
        String known = knownMaterialKind(materialKind);
        if (known == null) throw new LibraryValidationException("material_kind", "La clasificación no es válida");
        return known;
    }

    private static String knownMaterialKind(String value) {
        if (value == null) return null;
        return Arrays.stream(MaterialKind.values()).map(Enum::name)
                .filter(name -> name.equals(value.trim().toUpperCase(Locale.ROOT)))
                .findFirst().orElse(null);
    }

    private static LibraryItemOrigin parseOrigin(String origin) {
        try {
            return LibraryItemOrigin.valueOf(origin.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new LibraryValidationException("origin", "El origen no es válido");
        }
    }

    private static LibraryItemKind parseKind(String kind) {
        try {
            return LibraryItemKind.valueOf(kind == null ? "" : kind.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new LibraryValidationException("kind", "El tipo de elemento no es válido");
        }
    }


    private void deleteStoredFile(String key) {
        try {
            storage.deleteFile(key);
        } catch (RuntimeException e) {
            // Un archivo huérfano en MinIO no debe hacer fallar el borrado
            log.warn("No se pudo borrar el archivo {} de la biblioteca", key, e);
        }
    }

    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static String extensionOf(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(dot + 1).toLowerCase(Locale.ROOT) : "";
    }

    private static String stripExtension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }

    private static String truncate(String text, int max) {
        return text == null || text.length() <= max ? text : text.substring(0, max);
    }
}

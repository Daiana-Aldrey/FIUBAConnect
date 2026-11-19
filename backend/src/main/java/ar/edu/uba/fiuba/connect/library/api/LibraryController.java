package ar.edu.uba.fiuba.connect.library.api;

import ar.edu.uba.fiuba.connect.forum.application.ForumAccessService;
import ar.edu.uba.fiuba.connect.library.api.LibraryDtos.CreateItemRequest;
import ar.edu.uba.fiuba.connect.library.api.LibraryDtos.LibraryItemDto;
import ar.edu.uba.fiuba.connect.library.api.LibraryDtos.LibraryPage;
import ar.edu.uba.fiuba.connect.library.api.LibraryDtos.SavedPostStatus;
import ar.edu.uba.fiuba.connect.library.api.LibraryDtos.UpdateItemRequest;
import ar.edu.uba.fiuba.connect.library.application.LibraryService;
import ar.edu.uba.fiuba.connect.library.application.LibraryValidationException;
import ar.edu.uba.fiuba.connect.storage.StorageService;
import ar.edu.uba.fiuba.connect.user.api.ProfileDtos;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

import java.nio.charset.StandardCharsets;
import java.util.Set;

@RestController
@RequestMapping("/library")
@Tag(name = "Biblioteca personal", description = "Espacio privado de cada usuario para guardar recursos académicos")
public class LibraryController {

    private static final Set<String> INLINE_TYPES = Set.of("image/jpeg", "image/png", "image/webp", "application/pdf");

    private final LibraryService library;
    private final ForumAccessService access;
    private final StorageService storage;

    public LibraryController(LibraryService library, ForumAccessService access, StorageService storage) {
        this.library = library;
        this.access = access;
        this.storage = storage;
    }

    @GetMapping("/items")
    @Operation(summary = "Listar, buscar y filtrar los elementos de mi biblioteca")
    public LibraryPage list(@AuthenticationPrincipal OidcUser user,
                            @RequestParam(required = false) String q,
                            @RequestParam(required = false) String origin,
                            @RequestParam(required = false) String kind,
                            @RequestParam(name = "subject_code", required = false) String subjectCode,
                            @RequestParam(name = "material_kind", required = false) String materialKind,
                            @RequestParam(defaultValue = "recent") String sort,
                            @RequestParam(defaultValue = "0") int page,
                            @RequestParam(defaultValue = "24") int size) {
        return library.list(ownerId(user), q, origin, kind, subjectCode, materialKind, sort, page, size);
    }

    @GetMapping("/items/{id}")
    @Operation(summary = "Obtener un elemento de mi biblioteca")
    public LibraryItemDto get(@AuthenticationPrincipal OidcUser user, @PathVariable Long id) {
        return library.get(ownerId(user), id);
    }

    @PostMapping("/items")
    @Operation(summary = "Guardar una nota o un enlace")
    public ResponseEntity<LibraryItemDto> create(@AuthenticationPrincipal OidcUser user,
                                                 @RequestBody CreateItemRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(library.create(ownerId(user), request));
    }

    @PostMapping(value = "/items/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Subir una imagen o un documento")
    public ResponseEntity<LibraryItemDto> upload(@AuthenticationPrincipal OidcUser user,
                                                 @RequestParam("file") MultipartFile file,
                                                 @RequestParam(required = false) String title,
                                                 @RequestParam(required = false) String body,
                                                 @RequestParam(name = "subject_code", required = false) String subjectCode,
                                                 @RequestParam(name = "material_kind", required = false) String materialKind) {
        LibraryItemDto item = library.upload(ownerId(user), file, title, body, subjectCode, materialKind);
        return ResponseEntity.status(HttpStatus.CREATED).body(item);
    }

    @PutMapping("/items/{id}")
    @Operation(summary = "Editar un elemento de mi biblioteca")
    public LibraryItemDto update(@AuthenticationPrincipal OidcUser user, @PathVariable Long id,
                                 @RequestBody UpdateItemRequest request) {
        return library.update(ownerId(user), id, request);
    }

    @DeleteMapping("/items/{id}")
    @Operation(summary = "Eliminar un elemento de mi biblioteca (no afecta publicaciones del foro)")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal OidcUser user, @PathVariable Long id) {
        library.delete(ownerId(user), id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/items/{id}/file")
    @Operation(summary = "Ver o descargar el archivo de un elemento propio")
    public ResponseEntity<Resource> file(@AuthenticationPrincipal OidcUser user,
                                         @PathVariable Long id,
                                         @RequestParam(defaultValue = "false") boolean download) {
        LibraryService.StoredFile stored = library.file(ownerId(user), id);
        try {
            var metadata = storage.getObjectMetadata(stored.path());
            String mimeType = stored.mimeType() == null ? "application/octet-stream" : stored.mimeType();
            boolean inline = !download && INLINE_TYPES.contains(mimeType);
            ContentDisposition disposition = (inline ? ContentDisposition.inline() : ContentDisposition.attachment())
                    .filename(stored.fileName() == null ? "archivo" : stored.fileName(), StandardCharsets.UTF_8)
                    .build();
            ResponseEntity.BodyBuilder response = ResponseEntity.ok()
                    .contentType(MediaType.parseMediaType(mimeType))
                    .contentLength(metadata.contentLength())
                    .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                    .header(HttpHeaders.CACHE_CONTROL, "private, max-age=3600")
                    .header("X-Content-Type-Options", "nosniff");
            if (!inline) {
                response.header("Content-Security-Policy", "default-src 'none'; sandbox");
            }
            return response.body(new InputStreamResource(storage.getObject(stored.path())));
        } catch (NoSuchKeyException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Archivo no encontrado");
        }
    }

    @PostMapping("/posts/{postId}")
    @Operation(summary = "Guardar una publicación del foro en mi biblioteca (guarda solo la referencia)")
    public LibraryItemDto savePost(@AuthenticationPrincipal OidcUser user, @PathVariable Long postId) {
        return library.savePost(ownerId(user), postId);
    }

    @DeleteMapping("/posts/{postId}")
    @Operation(summary = "Quitar una publicación de mi biblioteca (la publicación sigue en el foro)")
    public ResponseEntity<Void> unsavePost(@AuthenticationPrincipal OidcUser user, @PathVariable Long postId) {
        library.unsavePost(ownerId(user), postId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/posts/{postId}")
    @Operation(summary = "Saber si una publicación está en mi biblioteca")
    public SavedPostStatus savedStatus(@AuthenticationPrincipal OidcUser user, @PathVariable Long postId) {
        return library.savedStatus(ownerId(user), postId);
    }

    @ExceptionHandler(LibraryValidationException.class)
    public ResponseEntity<ProfileDtos.ValidationErrors> handleValidation(LibraryValidationException e) {
        return ResponseEntity.badRequest().body(new ProfileDtos.ValidationErrors(e.getErrors()));
    }

    private Long ownerId(OidcUser user) {
        return access.requireCompleted(user.getSubject()).getId();
    }
}

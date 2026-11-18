package ar.edu.uba.fiuba.connect.storage;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

@RestController
@RequestMapping("/storage")
@Tag(name = "Storage", description = "Endpoints para la descarga y previsualización de archivos")
public class StorageController {

    private final StorageService storageService;

    public StorageController(StorageService storageService) {
        this.storageService = storageService;
    }

    @GetMapping("/{*filePath}")
    @Operation(summary = "Obtener archivo desde MinIO")
    public ResponseEntity<Resource> getFile(@PathVariable String filePath) {
        // En Spring Boot 3, {*filePath} captura la subruta con la barra inicial (ej: "/posts/113/file.pdf")
        String key = (filePath != null && filePath.startsWith("/")) ? filePath.substring(1) : filePath;

        if (key == null || key.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ruta de archivo no especificada");
        }

        // Los archivos de la biblioteca son privados y se sirven por /library/items/{id}/file
        if (key.replaceFirst("^/+", "").startsWith("library/") || key.contains("..")) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "El archivo solicitado no existe");
        }

        try {
            HeadObjectResponse metadata = storageService.getObjectMetadata(key);
            ResponseInputStream<GetObjectResponse> s3Stream = storageService.getObject(key);

            InputStreamResource resource = new InputStreamResource(s3Stream);

            String fileName = key.contains("/") ? key.substring(key.lastIndexOf('/') + 1) : key;
            String contentType = metadata.contentType();
            if (contentType == null || contentType.isBlank()) {
                contentType = "application/octet-stream";
            }

            // Sanitizar el nombre de archivo para evitar Header Injection (CRLF en el nombre)
            String safeFileName = fileName.replaceAll("[\\r\\n]+", "_");

            // Imágenes (siempre re-encodeadas a JPEG al subirlas) y PDFs (validados por magic bytes)
            // se sirven inline para que el visor de la publicación pueda previsualizarlos.
            // Todo lo demás se fuerza como descarga dentro de un sandbox.
            boolean previewable = contentType.startsWith("image/jpeg") || contentType.equals("application/pdf");
            ResponseEntity.BodyBuilder response = ResponseEntity.ok()
                    .contentType(MediaType.parseMediaType(contentType))
                    .contentLength(metadata.contentLength())
                    .header(HttpHeaders.CONTENT_DISPOSITION,
                            (previewable ? "inline" : "attachment") + "; filename=\"" + safeFileName + "\"")
                    .header("X-Content-Type-Options", "nosniff");
            if (key.startsWith("avatars/")) {
                response.header(HttpHeaders.CACHE_CONTROL, "no-store");
            }
            if (!previewable) {
                response.header("Content-Security-Policy", "default-src 'none'; sandbox");
            }
            return response.body(resource);

        } catch (NoSuchKeyException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "El archivo solicitado no existe");
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Error al recuperar el archivo", e);
        }
    }
}
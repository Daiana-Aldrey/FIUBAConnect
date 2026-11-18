package ar.edu.uba.fiuba.connect.storage;

import net.coobird.thumbnailator.Thumbnails;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;

/**
 * Valida y normaliza los archivos que suben los usuarios antes de guardarlos en MinIO.
 *
 * <p>Las imágenes se decodifican de verdad (ImageIO + plugin WebP) y se re-encodean a JPEG,
 * de modo que un archivo disfrazado de imagen nunca llega al storage. El resto de los adjuntos
 * solo se acepta si su extensión está en una allowlist; el MIME type guardado se deriva de la
 * extensión y no del header que manda el cliente.</p>
 */
@Service
public class ImageOptimizerService {

    public record ProcessedFile(InputStream inputStream, long sizeBytes, String contentType, String extension) {}

    /** Imágenes aceptadas (se convierten siempre a JPEG). */
    static final Set<String> IMAGE_EXTENSIONS = Set.of("jpg", "jpeg", "png", "webp", "gif");
    static final Set<String> AVATAR_EXTENSIONS = Set.of("jpg", "jpeg", "png", "webp");

    /** Documentos aceptados como adjuntos de publicaciones, con el MIME type que se guarda. */
    static final Map<String, String> DOCUMENT_TYPES = Map.ofEntries(
            Map.entry("pdf", "application/pdf"),
            Map.entry("txt", "text/plain"),
            Map.entry("md", "text/markdown"),
            Map.entry("csv", "text/csv"),
            Map.entry("doc", "application/msword"),
            Map.entry("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
            Map.entry("xls", "application/vnd.ms-excel"),
            Map.entry("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
            Map.entry("ppt", "application/vnd.ms-powerpoint"),
            Map.entry("pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation"),
            Map.entry("odt", "application/vnd.oasis.opendocument.text"),
            Map.entry("ods", "application/vnd.oasis.opendocument.spreadsheet"),
            Map.entry("odp", "application/vnd.oasis.opendocument.presentation"),
            Map.entry("zip", "application/zip")
    );

    public ProcessedFile processAvatar(MultipartFile file) throws IOException {
        String extension = extensionOf(file.getOriginalFilename());
        if (!AVATAR_EXTENSIONS.contains(extension)) {
            throw unsupported("El avatar debe ser una imagen JPG, PNG o WEBP");
        }
        return processImage(file, 400, 400, 0.80f);
    }

    public ProcessedFile processPostFile(MultipartFile file) throws IOException {
        String extension = extensionOf(file.getOriginalFilename());
        if (IMAGE_EXTENSIONS.contains(extension)) {
            return processImage(file, 1920, 1080, 0.80f);
        }
        String contentType = DOCUMENT_TYPES.get(extension);
        if (contentType == null) {
            throw unsupported("Tipo de archivo no permitido. Formatos aceptados: imágenes, PDF, documentos de Office/OpenDocument, TXT, MD, CSV y ZIP");
        }
        if ("pdf".equals(extension) && !startsWith(file, "%PDF")) {
            throw unsupported("El archivo no es un PDF válido");
        }
        return new ProcessedFile(file.getInputStream(), file.getSize(), contentType, extension);
    }

    private ProcessedFile processImage(MultipartFile file, int maxWidth, int maxHeight, float quality) throws IOException {
        byte[] rawBytes = file.getBytes();

        // Decodificar de verdad: evita que un .html o .svg malicioso se disfrace de imagen.
        BufferedImage img;
        try (InputStream inputStream = new ByteArrayInputStream(rawBytes)) {
            img = ImageIO.read(inputStream);
        }
        if (img == null) {
            throw unsupported("El archivo no es una imagen válida");
        }

        // Pasar los bytes originales a Thumbnailator para que aplique la orientación EXIF (fotos de celular)
        // antes de re-encodear a JPEG sin metadatos.
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        var builder = Thumbnails.of(new ByteArrayInputStream(rawBytes))
                .useExifOrientation(true)
                .outputFormat("jpg")
                .outputQuality(quality);

        if (img.getWidth() <= maxWidth && img.getHeight() <= maxHeight) {
            builder.scale(1.0);
        } else {
            builder.size(maxWidth, maxHeight);
        }
        builder.toOutputStream(outputStream);

        byte[] bytes = outputStream.toByteArray();
        return new ProcessedFile(new ByteArrayInputStream(bytes), bytes.length, "image/jpeg", "jpg");
    }

    private static boolean startsWith(MultipartFile file, String magic) throws IOException {
        byte[] expected = magic.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        try (InputStream in = file.getInputStream()) {
            byte[] head = in.readNBytes(expected.length);
            return java.util.Arrays.equals(head, expected);
        }
    }

    static String extensionOf(String fileName) {
        if (fileName != null && fileName.lastIndexOf('.') > 0) {
            return fileName.substring(fileName.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        }
        return "";
    }

    private static ResponseStatusException unsupported(String message) {
        return new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, message);
    }
}

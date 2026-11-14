package ar.edu.uba.fiuba.connect.storage;

import net.coobird.thumbnailator.Thumbnails;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import javax.imageio.ImageIO;

@Service
public class ImageOptimizerService {

    public record ProcessedFile(InputStream inputStream, long sizeBytes, String contentType, String extension) {}

    public ProcessedFile processAvatar(MultipartFile file) throws IOException {
        return processImage(file, 400, 400, 0.80f);
    }

    public ProcessedFile processPostFile(MultipartFile file) throws IOException {
        return processImage(file, 1920, 1080, 0.80f);
    }

    private ProcessedFile processImage(MultipartFile file, int maxWidth, int maxHeight, float quality) throws IOException {
        String contentType = file.getContentType();
        boolean isDeclaredImage = contentType != null && contentType.startsWith("image/");

        // Si declara ser imagen, validar que realmente lo sea (magic bytes + decodificación)
        // para evitar que un archivo .html o .svg malicioso se disfracé de imagen.
        if (isDeclaredImage) {
            try (var inputStream = file.getInputStream()) {
                BufferedImage img = ImageIO.read(inputStream);
                if (img == null) {
                    throw new IOException("El archivo no es una imagen válida");
                }
            }
        }

        if (!isDeclaredImage) {
            return new ProcessedFile(
                    file.getInputStream(),
                    file.getSize(),
                    contentType != null ? contentType : "application/octet-stream",
                    getFileExtension(file.getOriginalFilename())
            );
        }

        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();

        Thumbnails.of(file.getInputStream())
                .size(maxWidth, maxHeight)
                .outputFormat("jpg")
                .outputQuality(quality)
                .toOutputStream(outputStream);

        byte[] bytes = outputStream.toByteArray();
        return new ProcessedFile(
                new ByteArrayInputStream(bytes),
                bytes.length,
                "image/jpeg",
                "jpg"
        );
    }

    private String getFileExtension(String fileName) {
        if (fileName != null && fileName.lastIndexOf('.') > 0) {
            return fileName.substring(fileName.lastIndexOf('.') + 1);
        }
        return "bin";
    }
}
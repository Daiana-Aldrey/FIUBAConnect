package ar.edu.uba.fiuba.connect.storage;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.springframework.web.server.ResponseStatusException;

class ImageOptimizerServiceTest {

    @Test
    void testProcessPostImage() throws Exception {
        BufferedImage img = new BufferedImage(800, 600, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.BLUE);
        g.fillRect(0, 0, 800, 600);
        g.dispose();

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", baos);

        MockMultipartFile file = new MockMultipartFile("file", "ejercicio.png", "image/png", baos.toByteArray());
        ImageOptimizerService service = new ImageOptimizerService();
        var processed = service.processPostFile(file);

        assertNotNull(processed);
        assertEquals("image/jpeg", processed.contentType());
        assertEquals("jpg", processed.extension());
        assertTrue(processed.sizeBytes() > 0);
    }

    @Test
    void testProcessNonImage() throws Exception {
        byte[] pdfBytes = "%PDF-1.4 mock pdf content".getBytes();
        MockMultipartFile file = new MockMultipartFile("file", "apunte.pdf", "application/pdf", pdfBytes);
        ImageOptimizerService service = new ImageOptimizerService();
        var processed = service.processPostFile(file);

        assertNotNull(processed);
        assertEquals("application/pdf", processed.contentType());
        assertEquals("pdf", processed.extension());
        assertEquals(pdfBytes.length, processed.sizeBytes());
    }

    @Test
    void rejectsHtmlDisguisedAsImage() {
        MockMultipartFile file = new MockMultipartFile("file", "foto.png", "image/png", "<html><script>alert(1)</script></html>".getBytes());
        assertThrows(ResponseStatusException.class, () -> new ImageOptimizerService().processPostFile(file));
    }

    @Test
    void rejectsExtensionsOutsideAllowlist() {
        MockMultipartFile file = new MockMultipartFile("file", "pagina.html", "text/plain", "<html></html>".getBytes());
        assertThrows(ResponseStatusException.class, () -> new ImageOptimizerService().processPostFile(file));
    }

    @Test
    void rejectsFakePdf() {
        MockMultipartFile file = new MockMultipartFile("file", "apunte.pdf", "application/pdf", "<svg onload=alert(1)>".getBytes());
        assertThrows(ResponseStatusException.class, () -> new ImageOptimizerService().processPostFile(file));
    }

    @Test
    void avatarMustBeAnImage() {
        MockMultipartFile file = new MockMultipartFile("file", "avatar.pdf", "application/pdf", "%PDF-1.4".getBytes());
        assertThrows(ResponseStatusException.class, () -> new ImageOptimizerService().processAvatar(file));
    }

    @Test
    void storedContentTypeComesFromExtensionNotClientHeader() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "notas.txt", "text/html", "hola".getBytes());
        assertEquals("text/plain", new ImageOptimizerService().processPostFile(file).contentType());
    }

    @Test
    void avatarAppliesExifOrientationBeforeSaving() throws Exception {
        BufferedImage raw = new BufferedImage(200, 100, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = raw.createGraphics();
        g.setColor(Color.RED);
        g.fillRect(0, 0, 200, 100);
        g.dispose();

        ByteArrayOutputStream jpegOut = new ByteArrayOutputStream();
        ImageIO.write(raw, "jpg", jpegOut);
        byte[] baseJpeg = jpegOut.toByteArray();

        // Insertar segmento APP1 con orientación EXIF = 6 (rotación 90° horario) tras SOI (FF D8)
        byte[] exifApp1 = new byte[] {
                (byte) 0xFF, (byte) 0xE1, 0x00, 0x22,
                'E', 'x', 'i', 'f', 0x00, 0x00,
                'M', 'M', 0x00, 0x2A, 0x00, 0x00, 0x00, 0x08,
                0x00, 0x01,
                0x01, 0x12, 0x00, 0x03, 0x00, 0x00, 0x00, 0x01, 0x00, 0x06, 0x00, 0x00,
                0x00, 0x00, 0x00, 0x00
        };
        ByteArrayOutputStream withExif = new ByteArrayOutputStream();
        withExif.write(baseJpeg, 0, 2);
        withExif.write(exifApp1);
        withExif.write(baseJpeg, 2, baseJpeg.length - 2);

        MockMultipartFile file = new MockMultipartFile("file", "selfie.jpg", "image/jpeg", withExif.toByteArray());
        var processed = new ImageOptimizerService().processAvatar(file);

        BufferedImage output = ImageIO.read(processed.inputStream());
        assertNotNull(output);
        assertEquals(100, output.getWidth());
        assertEquals(200, output.getHeight());
    }
}

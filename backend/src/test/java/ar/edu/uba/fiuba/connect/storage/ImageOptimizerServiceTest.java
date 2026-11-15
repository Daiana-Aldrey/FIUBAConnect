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
}

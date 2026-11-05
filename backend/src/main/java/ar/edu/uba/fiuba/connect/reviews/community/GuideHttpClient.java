package ar.edu.uba.fiuba.connect.reviews.community;

import org.jsoup.Jsoup;
import org.springframework.stereotype.Component;
import java.io.IOException;
import java.io.UncheckedIOException;

@Component
public class GuideHttpClient {
    private static final int MAX_BYTES = 2_000_000;
    private final CommunityGuideProperties properties;
    public GuideHttpClient(CommunityGuideProperties properties) { this.properties = properties; }
    public String fetch() {
        properties.sourceUrl(); // Validar el ID antes de construir una URL de host fijo.
        String url = "https://docs.google.com/document/d/" + properties.getDocumentId() + "/export?format=html";
        try {
            var response = Jsoup.connect(url).userAgent("FIUBAConnect/1.0 community-guide")
                .timeout(8000).maxBodySize(MAX_BYTES).followRedirects(true).execute();
            if (response.statusCode() != 200 || response.contentType() == null
                    || !response.contentType().toLowerCase(java.util.Locale.ROOT).contains("text/html")
                    || response.bodyAsBytes().length >= MAX_BYTES)
                throw new IllegalStateException("Respuesta comunitaria inválida o demasiado grande");
            return response.body();
        } catch (IOException exception) { throw new UncheckedIOException(exception); }
    }
}

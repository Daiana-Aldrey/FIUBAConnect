package ar.edu.uba.fiuba.connect.reviews.community;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import static ar.edu.uba.fiuba.connect.reviews.community.GuideModel.*;

public final class GuideParser {
    private static final Pattern CODE = Pattern.compile("\\(([A-Z]{2}[0-9]{3})\\)");
    private static final Pattern DATE = Pattern.compile("(?i)Actualizado\\s+en\\s+(?:(20[0-9]{2})\\s*C([12])|([12])\\s*C\\s*(20[0-9]{2}))(?![0-9])");
    private static final class Part {
        String title, anchor;
        Period period;
        final List<Block> blocks = new ArrayList<>();
        Part(Element element) { title = element.text(); anchor = element.id().matches("[A-Za-z0-9_.-]+") ? element.id() : ""; }
        Content content() { return new Content(title, anchor, period, List.copyOf(blocks)); }
    }
    private static final class Entry {
        String code;
        Part general;
        final List<Part> chairs = new ArrayList<>();
        Entry(String code, Element heading) { this.code = code; general = new Part(heading); }
        Subject subject() { return new Subject(code, general.content(), chairs.stream().map(Part::content).toList()); }
    }
    public Document parse(String html) {
        var dom = Jsoup.parse(html);
        // No interpretar una exportación que identifique cambios pendientes como contenido aceptado.
        if (!dom.select("ins,del,[data-suggestion-id],[data-suggestion-type]").isEmpty())
            throw new IllegalArgumentException("La exportación contiene marcas de sugerencias");
        dom.select("script,style,noscript").remove();
        List<Entry> entries = new ArrayList<>();
        Entry current = null;
        Part part = null;
        for (Element element : dom.select("h1,h2,h3,h4,h5,h6,p,li")) {
            String tag = element.tagName();
            if (tag.equals("h1")) { current = null; part = null; continue; }
            if (tag.equals("h2")) {
                var code = CODE.matcher(element.text());
                current = code.find() ? new Entry(code.group(1), element) : null;
                if (current != null) entries.add(current);
                part = current == null ? null : current.general;
                continue;
            }
            if (current == null) continue;
            if (tag.equals("h3") || tag.equals("h4")) {
                part = new Part(element); current.chairs.add(part); continue;
            }
            // Evitar duplicar los párrafos contenidos dentro de un ítem de lista.
            if (element.parents().stream().anyMatch(parent -> parent.tagName().equals("li"))) continue;
            String text = element.text().trim();
            if (text.isEmpty()) continue;
            var date = DATE.matcher(text);
            if (date.find()) {
                part.period = date.group(1) != null ? new Period(Integer.parseInt(date.group(1)), Integer.parseInt(date.group(2)))
                    : new Period(Integer.parseInt(date.group(4)), Integer.parseInt(date.group(3)));
                if (text.matches("(?i)^\\(?Actualizado\\s+en.*\\)?$")) continue;
            }
            List<Link> links = new ArrayList<>();
            for (Element link : element.select("a[href]")) {
                String safe = safeUrl(link.attr("href"));
                if (safe != null) links.add(new Link(link.text().isBlank() ? "Abrir enlace" : link.text(), safe));
            }
            part.blocks.add(new Block(text, List.copyOf(links)));
        }
        if (entries.isEmpty()) throw new IllegalArgumentException("No se reconoció la estructura de materias de la fuente");
        return new Document(entries.stream().map(Entry::subject).toList());
    }
    static String safeUrl(String raw) {
        try {
            URI uri = URI.create(raw);
            if ("www.google.com".equals(uri.getHost()) && "/url".equals(uri.getPath()) && uri.getRawQuery() != null) {
                for (String parameter : uri.getRawQuery().split("&")) if (parameter.startsWith("q=")) {
                    uri = URI.create(URLDecoder.decode(parameter.substring(2), StandardCharsets.UTF_8)); break;
                }
            }
            return ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                && uri.getHost() != null && uri.getUserInfo() == null ? uri.toASCIIString() : null;
        } catch (IllegalArgumentException exception) { return null; }
    }
}

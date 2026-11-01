package ar.edu.uba.fiuba.connect.reviews.community;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class GuideParserTest {
 @Test void parsesScopedContentDatesAndSafeLinks() {
  var doc = new GuideParser().parse("<h2 id='h.a'>Redes (TA048)</h2><p>General</p><h4>Hamelin</h4><p>Actualizado en 2026C1</p><ul><li>Práctica <a href='https://example.org'>Guía</a><a href='javascript:alert(1)'>Mal</a></li></ul><h2>Sin código</h2><p>No asociar</p>");
  var s=doc.subjects().getFirst(); assertEquals("TA048",s.code()); assertEquals(1,s.general().blocks().size());
  var c=s.chairs().getFirst(); assertEquals(new GuideModel.Period(2026,1),c.updatedIn()); assertEquals(1,c.blocks().size()); assertEquals(1,c.blocks().getFirst().links().size());
 }
 @Test void rejectsInvalidPagesAndSuggestionMarkers() {
  assertThrows(IllegalArgumentException.class,()->new GuideParser().parse("<p>Iniciar sesión</p>"));
  assertThrows(IllegalArgumentException.class,()->new GuideParser().parse("<h2>X (TA048)</h2><ins>Pendiente</ins>"));
 }
 @Test void acceptsAlternateDateButDoesNotGuessMalformedDate() {
  var d=new GuideParser().parse("<h2>X (TA048)</h2><h4>A</h4><p>Actualizado en 1C2026</p><h4>B</h4><p>Actualizado en 2026C21</p>");
  assertEquals(new GuideModel.Period(2026,1),d.subjects().getFirst().chairs().getFirst().updatedIn());
  assertNull(d.subjects().getFirst().chairs().get(1).updatedIn());
 }
 @Test void unwrapsOnlySafeLinks() {
  assertEquals("https://example.org/a",GuideParser.safeUrl("https://www.google.com/url?q=https%3A%2F%2Fexample.org%2Fa&sa=D"));
  assertNull(GuideParser.safeUrl("https://user:password@example.org"));
  assertNull(GuideParser.safeUrl("javascript:alert(1)"));
 }
}

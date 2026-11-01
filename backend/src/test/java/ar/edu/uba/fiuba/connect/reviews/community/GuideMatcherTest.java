package ar.edu.uba.fiuba.connect.reviews.community;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
class GuideMatcherTest {
 final CommunityGuideProperties properties=new CommunityGuideProperties();
 final GuideModel.Document doc=new GuideParser().parse("<h2>Redes (TA048)</h2><p>General</p><h4>Hamelin</h4><p>A</p><h4>Volpi</h4><p>B</p>");
 @Test void matchesFullTeacherNamesWithoutGuessingOtherSubjects() {
  var match=GuideMatcher.match(doc,"TA048","01A",List.of("Alvarez Hamelin Jose Ignacio (Profesor/a Titular/a)"),properties);
  assertEquals("Hamelin",match.chair().title());
  assertEquals("subject_not_found",GuideMatcher.match(doc,"CB100","01",List.of("Hamelin"),properties).status());
 }
 @Test void acceptsShortSurnamesAsWholeWords() {
  var d=new GuideParser().parse("<h2>Materia (CB051)</h2><h4>Re (Mariano)</h4><p>Texto</p>");
  assertEquals("matched",GuideMatcher.match(d,"CB051","01",List.of("Re Mariano (Profesor/a Adjunto/a)"),properties).status());
  assertEquals("chair_not_found",GuideMatcher.match(d,"CB051","01",List.of("Reyes Mariano"),properties).status());
 }
 @Test void preservesGeneralInformationWhenAmbiguousOrMissing() {
  var match=GuideMatcher.match(doc,"TA048","01",List.of("Hamelin", "Volpi"),properties);
  assertEquals("ambiguous_chair",match.status()); assertNull(match.chair()); assertNotNull(match.general());
  assertEquals("chair_not_found",GuideMatcher.match(doc,"TA048","01",List.of("Otro"),properties).status());
 }
 @Test void aliasesAreExplicitAndCombinedAccentedNamesMatch() {
  properties.setSubjectAliases(Map.of("OLD","TA048")); properties.setChairAliases(Map.of("OLD:01","Volpi"));
  assertEquals("Volpi",GuideMatcher.match(doc,"OLD","01",List.of(),properties).chair().title());
  var combined=new GuideParser().parse("<h2>X (CB100)</h2><h4>Buchwald-Genender [anterior]</h4><p>Texto</p>");
  assertEquals("matched",GuideMatcher.match(combined,"CB100","02",List.of("Búch wald", "Genender Peña Ezequiel (Jefe/a)"),properties).status());
 }
}

package ar.edu.uba.fiuba.connect.scheduler.infrastructure.parser;

import ar.edu.uba.fiuba.connect.scheduler.domain.Modality;
import ar.edu.uba.fiuba.connect.user.domain.Campus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.List;
import org.springframework.core.io.ClassPathResource;

import static org.assertj.core.api.Assertions.assertThat;

class AcademicOfferPdfParserTest {

    private ParserProvisorio parser;

    @BeforeEach
    void setUp() {
        parser = new ParserProvisorio();
    }

    @Test
    @DisplayName("Debe parsear correctamente materias, comisiones, cupos y horarios múltiples")
    void shouldParseRawPdfTextCorrectly() {
        String rawPdfContent = """
                CB100 Algoritmos y Estructuras de Datos
                Comisión Curso 01A - Buchwald / Mendez
                Cupo: 110
                Miércoles 17:00-20:00 (Teórica Obligatoria) Jueves 18:00-21:00 (Práctica)

                CB002 Álgebra Lineal
                Comisión Curso 02 - Vargas / Torlasco
                Cupo: 60
                Lunes 11:00-13:00 (Práctica Obligatoria)
                """;

        List<ParsedSectionDto> sections = parser.parseText(rawPdfContent);

        assertThat(sections).hasSize(2);

        // Validación Comisión 1 (Algoritmos)
        ParsedSectionDto section1 = sections.get(0);
        assertThat(section1.subjectCode()).isEqualTo("CB100");
        assertThat(section1.subjectName()).isEqualTo("Algoritmos y Estructuras de Datos");
        assertThat(section1.courseCode()).isEqualTo("01A");
        assertThat(section1.professors()).isEqualTo("Buchwald / Mendez");
        assertThat(section1.capacity()).isEqualTo(110);
        assertThat(section1.schedules()).hasSize(2);

        assertThat(section1.schedules().get(0).day()).isEqualTo(DayOfWeek.WEDNESDAY);
        assertThat(section1.schedules().get(0).startTime()).isEqualTo(LocalTime.of(17, 0));
        assertThat(section1.schedules().get(0).endTime()).isEqualTo(LocalTime.of(20, 0));
        assertThat(section1.schedules().get(0).classType()).isEqualTo("Teórica Obligatoria");

        assertThat(section1.schedules().get(1).day()).isEqualTo(DayOfWeek.THURSDAY);
        assertThat(section1.schedules().get(1).startTime()).isEqualTo(LocalTime.of(18, 0));

        // Validación Comisión 2 (Álgebra)
        ParsedSectionDto section2 = sections.get(1);
        assertThat(section2.subjectCode()).isEqualTo("CB002");
        assertThat(section2.courseCode()).isEqualTo("02");
        assertThat(section2.capacity()).isEqualTo(60);
        assertThat(section2.schedules()).hasSize(1);
        assertThat(section2.schedules().get(0).day()).isEqualTo(DayOfWeek.MONDAY);
    }

    @Test
    @DisplayName("Debe extraer comisiones del archivo HTML oferta.txt")
    void shouldParseActualOfertaText() throws Exception {
        String offerHtml = new String(
                new ClassPathResource("oferta.txt").getInputStream().readAllBytes(),
                StandardCharsets.UTF_8);

        List<ParsedSectionDto> sections = parser.parseText(
                offerHtml, Campus.PASEO_COLON, Modality.PRESENCIAL);

        assertThat(sections).isNotEmpty();
        assertThat(sections.get(0).subjectCode()).isEqualTo("CB002");
        assertThat(sections.get(0).courseCode()).isEqualTo("01A");
        assertThat(sections.get(0).capacity()).isEqualTo(63);
        assertThat(sections.get(0).schedules()).isNotEmpty();

        ParsedSectionDto sectionWithoutCapacity = sections.stream()
            .filter(section -> section.subjectCode().equals("TA023"))
            .findFirst()
            .orElseThrow();
        assertThat(sectionWithoutCapacity.capacity()).isNull();
    }
}
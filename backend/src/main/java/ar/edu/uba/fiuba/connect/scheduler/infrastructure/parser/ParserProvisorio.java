package ar.edu.uba.fiuba.connect.scheduler.infrastructure.parser;

import ar.edu.uba.fiuba.connect.scheduler.domain.Modality;
import ar.edu.uba.fiuba.connect.user.domain.Campus;
import java.time.DayOfWeek;
import org.springframework.stereotype.Component;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class ParserProvisorio {

    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm");

    private static final Pattern COURSE_PATTERN = Pattern.compile("Comisión Curso\\s+([A-Z0-9]+)\\s*-\\s*(.+)");
    
    private static final Pattern SUBJECT_PATTERN = Pattern.compile("^([A-Z0-9]{5})\\s+(.+)$");
    
    private static final Pattern SCHEDULE_PATTERN = Pattern.compile(
            "(Lunes|Martes|Miércoles|Miercoles|Jueves|Viernes|Sábado|Sabado)\\s+(\\d{2}:\\d{2})-(\\d{2}:\\d{2})\\s*\\(([^)]+)\\)"
    );

    private static final Pattern CAPACITY_PATTERN = Pattern.compile("Cupo:\\s*(\\d+)");
    private static final Pattern CAMPUS_PATTERN = Pattern.compile("Sede:\\s*(PASEO_COLON|LAS_HERAS)");
    private static final Pattern MODALITY_PATTERN = Pattern.compile("Modalidad:\\s*(PRESENCIAL|VIRTUAL|HIBRIDO)");

    public List<ParsedSectionDto> parseText(String rawText) {
        return parseText(rawText, null, null);
    }

    public List<ParsedSectionDto> parseText(String rawText, Campus defaultCampus, Modality defaultModality) {
        if (rawText.contains("comision-item")) {
            return parseHtml(rawText, defaultCampus, defaultModality);
        }
        return parsePlainText(rawText, defaultCampus, defaultModality);
    }

    private List<ParsedSectionDto> parseHtml(String rawHtml, Campus defaultCampus, Modality defaultModality) {
        if (defaultCampus == null || defaultModality == null) {
            throw new IllegalArgumentException("La oferta HTML requiere sede y modalidad predeterminadas.");
        }

        List<ParsedSectionDto> parsedSections = new ArrayList<>();
        Document document = Jsoup.parse(rawHtml);
        for (Element card : document.select("a.comision-item")) {
            String subjectCode = card.attr("data-codigo").trim();
            String subjectName = card.attr("data-materia").trim();
            String professors = card.attr("data-docentes").trim();
            Element heading = card.selectFirst("h6");
            if (subjectCode.isEmpty() || subjectName.isEmpty() || professors.isEmpty() || heading == null) {
                throw new IllegalArgumentException("Tarjeta de comisión incompleta en la oferta HTML.");
            }

            Matcher courseMatcher = COURSE_PATTERN.matcher(heading.text());
            if (!courseMatcher.find()) {
                throw new IllegalArgumentException("No se pudo leer el código de curso: " + heading.text());
            }

            Matcher capacityMatcher = CAPACITY_PATTERN.matcher(card.select(".badge.bg-info").text());
            Integer capacity = capacityMatcher.find()
                    ? Integer.parseInt(capacityMatcher.group(1))
                    : null;

            List<ParsedScheduleDto> schedules = new ArrayList<>();
            for (Element scheduleElement : card.select(".badge.bg-secondary")) {
                Matcher scheduleMatcher = SCHEDULE_PATTERN.matcher(scheduleElement.text());
                if (!scheduleMatcher.find()) {
                    throw new IllegalArgumentException("Horario inválido: " + scheduleElement.text());
                }
                schedules.add(new ParsedScheduleDto(
                        mapDay(scheduleMatcher.group(1)),
                        LocalTime.parse(scheduleMatcher.group(2), TIME_FORMATTER),
                        LocalTime.parse(scheduleMatcher.group(3), TIME_FORMATTER),
                        scheduleMatcher.group(4)
                ));
            }

            parsedSections.add(new ParsedSectionDto(
                    subjectCode,
                    subjectName,
                    courseMatcher.group(1),
                    professors,
                    capacity,
                    defaultCampus,
                    defaultModality,
                    schedules
            ));
        }
        return parsedSections;
    }

    private List<ParsedSectionDto> parsePlainText(
            String rawText,
            Campus defaultCampus,
            Modality defaultModality) {
        List<ParsedSectionDto> parsedSections = new ArrayList<>();
        String[] lines = rawText.split("\\r?\\n");

        String currentCourseCode = null;
        String currentProfessors = null;
        String currentSubjectCode = null;
        String currentSubjectName = null;
        Integer currentCapacity = 0;
        Campus currentCampus = defaultCampus;
        Modality currentModality = defaultModality;
        List<ParsedScheduleDto> currentSchedules = new ArrayList<>();

        for (String line : lines) {
            String trimmedLine = line.trim();
            if (trimmedLine.isEmpty()) continue;

            // 1. Detectar inicio de comisión
            Matcher courseMatcher = COURSE_PATTERN.matcher(trimmedLine);
            if (courseMatcher.find()) {
                if (currentCourseCode != null && currentSubjectCode != null) {
                    parsedSections.add(new ParsedSectionDto(
                            currentSubjectCode, currentSubjectName, currentCourseCode,
                            currentProfessors, currentCapacity, currentCampus, currentModality,
                            new ArrayList<>(currentSchedules)
                    ));
                    currentSchedules.clear();
                }
                currentCourseCode = courseMatcher.group(1);
                currentProfessors = courseMatcher.group(2);
                currentCapacity = 0;
                currentCampus = defaultCampus;
                currentModality = defaultModality;
                continue;
            }

            Matcher subjectMatcher = SUBJECT_PATTERN.matcher(trimmedLine);
            if (subjectMatcher.find()) {
                if (currentCourseCode != null
                        && currentSubjectCode != null
                        && !currentSubjectCode.equals(subjectMatcher.group(1))) {
                    parsedSections.add(new ParsedSectionDto(
                            currentSubjectCode, currentSubjectName, currentCourseCode,
                            currentProfessors, currentCapacity, currentCampus, currentModality,
                            new ArrayList<>(currentSchedules)
                    ));
                    currentCourseCode = null;
                    currentProfessors = null;
                    currentCapacity = 0;
                    currentCampus = defaultCampus;
                    currentModality = defaultModality;
                    currentSchedules.clear();
                }
                currentSubjectCode = subjectMatcher.group(1);
                currentSubjectName = subjectMatcher.group(2);
                continue;
            }

            Matcher capacityMatcher = CAPACITY_PATTERN.matcher(trimmedLine);
            if (capacityMatcher.find()) {
                currentCapacity = Integer.parseInt(capacityMatcher.group(1));
                continue;
            }

            Matcher campusMatcher = CAMPUS_PATTERN.matcher(trimmedLine);
            if (campusMatcher.find()) {
                currentCampus = Campus.valueOf(campusMatcher.group(1));
                continue;
            }

            Matcher modalityMatcher = MODALITY_PATTERN.matcher(trimmedLine);
            if (modalityMatcher.find()) {
                currentModality = Modality.valueOf(modalityMatcher.group(1));
                continue;
            }

            Matcher scheduleMatcher = SCHEDULE_PATTERN.matcher(trimmedLine);
            while (scheduleMatcher.find()) {
                String dayStr = scheduleMatcher.group(1);
                String startTimeStr = scheduleMatcher.group(2);
                String endTimeStr = scheduleMatcher.group(3);
                String classType = scheduleMatcher.group(4);

                DayOfWeek day = mapDay(dayStr);
                LocalTime startTime = LocalTime.parse(startTimeStr, TIME_FORMATTER);
                LocalTime endTime = LocalTime.parse(endTimeStr, TIME_FORMATTER);

                currentSchedules.add(new ParsedScheduleDto(day, startTime, endTime, classType));
            }
        }

        if (currentCourseCode != null && currentSubjectCode != null) {
            parsedSections.add(new ParsedSectionDto(
                    currentSubjectCode, currentSubjectName, currentCourseCode,
                    currentProfessors, currentCapacity, currentCampus, currentModality,
                    new ArrayList<>(currentSchedules)
            ));
        }

        return parsedSections;
    }

    private DayOfWeek mapDay(String dayStr) {
        return switch (dayStr.toLowerCase()) {
            case "lunes" -> DayOfWeek.MONDAY;
            case "martes" -> DayOfWeek.TUESDAY;
            case "miércoles", "miercoles" -> DayOfWeek.WEDNESDAY;
            case "jueves" -> DayOfWeek.THURSDAY;
            case "viernes" -> DayOfWeek.FRIDAY;
            case "sábado", "sabado" -> DayOfWeek.SATURDAY;
            default -> throw new IllegalArgumentException("Día no soportado: " + dayStr);
        };
    }
}
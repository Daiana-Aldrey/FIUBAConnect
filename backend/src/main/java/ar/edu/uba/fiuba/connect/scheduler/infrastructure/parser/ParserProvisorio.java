package ar.edu.uba.fiuba.connect.scheduler.infrastructure.parser;

import ar.edu.uba.fiuba.connect.scheduler.domain.Modality;
import ar.edu.uba.fiuba.connect.user.domain.Campus;
import java.time.DayOfWeek;
import org.springframework.stereotype.Component;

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
        List<ParsedSectionDto> parsedSections = new ArrayList<>();
        String[] lines = rawText.split("\\r?\\n");

        String currentCourseCode = null;
        String currentProfessors = null;
        String currentSubjectCode = null;
        String currentSubjectName = null;
        Integer currentCapacity = 0;
        Campus currentCampus = null;
        Modality currentModality = null;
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
                currentCampus = null;
                currentModality = null;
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
                    currentCampus = null;
                    currentModality = null;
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
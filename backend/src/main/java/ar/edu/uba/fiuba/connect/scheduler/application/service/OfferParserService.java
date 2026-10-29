package ar.edu.uba.fiuba.connect.scheduler.application.service;

import ar.edu.uba.fiuba.connect.scheduler.domain.AcademicPeriod;
import ar.edu.uba.fiuba.connect.scheduler.domain.Modality;
import ar.edu.uba.fiuba.connect.scheduler.domain.SectionEntity;
import ar.edu.uba.fiuba.connect.scheduler.domain.SectionScheduleEntity;
import ar.edu.uba.fiuba.connect.scheduler.domain.Subject;
import ar.edu.uba.fiuba.connect.user.domain.Campus;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.SectionRepository;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.SectionScheduleRepository;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.SubjectRepository;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.parser.ParserProvisorio;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.parser.ParsedScheduleDto;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.parser.ParsedSectionDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/**
 * Ingresa las comisiones de la oferta a la tabla única de materias.
 *
 * El catálogo manda: cada comisión se resuelve contra academic_subjects por
 * código de oferta. Si el código no corresponde a una materia del plan (por
 * ejemplo, materias de otra carrera incluidas en la página de oferta), la
 * comisión se descarta y se avisa en el log.
 */
@Service
public class OfferParserService {

    private static final Logger LOGGER = LoggerFactory.getLogger(OfferParserService.class);

    private final ParserProvisorio parser;
    private final SubjectRepository subjectRepository;
    private final SectionRepository sectionRepository;
    private final SectionScheduleRepository scheduleRepository;

    public OfferParserService(
            ParserProvisorio parser,
            SubjectRepository subjectRepository,
            SectionRepository sectionRepository,
            SectionScheduleRepository scheduleRepository) {
        this.parser = parser;
        this.subjectRepository = subjectRepository;
        this.sectionRepository = sectionRepository;
        this.scheduleRepository = scheduleRepository;
    }

    @Transactional
    public int parseAndIngestText(
            String rawText,
            AcademicPeriod period,
            String careerCode,
            String planCode) {
        return parseAndIngestText(
                rawText, period, careerCode, planCode, Campus.PASEO_COLON, Modality.PRESENCIAL);
    }

    @Transactional
    public int parseAndIngestText(
            String rawText,
            AcademicPeriod period,
            String careerCode,
            String planCode,
            Campus defaultCampus,
            Modality defaultModality) {
        List<ParsedSectionDto> parsedDtos = parser.parseText(rawText, defaultCampus, defaultModality);
        int ingestedSections = 0;

        for (ParsedSectionDto dto : parsedDtos) {
            Optional<Subject> subject = subjectRepository
                    .findByCareerCodeAndPlanCodeAndCode(careerCode, planCode, dto.subjectCode());

            if (subject.isEmpty()) {
                LOGGER.warn(
                        "Se descarta la comisión {} de {}: no hay materia en el catálogo {} / {}.",
                        dto.courseCode(), dto.subjectCode(), careerCode, planCode);
                continue;
            }

            if (sectionRepository.existsByAcademicPeriodAndSubjectAndCourseCode(
                    period, subject.get(), dto.courseCode())) {
                continue;
            }

            SectionEntity section = new SectionEntity();
            section.setSubject(subject.get());
            section.setAcademicPeriod(period);
            section.setCourseCode(dto.courseCode());
            section.setProfessors(List.of(dto.professors().split("\\s*,\\s*")));
            section.setCapacity(dto.capacity());
            section.setCampus(dto.campus());
            section.setModality(dto.modality().name());

            SectionEntity savedSection = sectionRepository.save(section);
            ingestedSections++;

            for (ParsedScheduleDto scheduleDto : dto.schedules()) {
                SectionScheduleEntity schedule = new SectionScheduleEntity();
                schedule.setSection(savedSection);
                schedule.setDayOfWeek(scheduleDto.day());
                schedule.setStartTime(scheduleDto.startTime());
                schedule.setEndTime(scheduleDto.endTime());
                schedule.setClassType(scheduleDto.classType());

                scheduleRepository.save(schedule);
            }
        }

        return ingestedSections;
    }
}

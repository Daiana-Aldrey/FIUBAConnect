package ar.edu.uba.fiuba.connect.scheduler.application.service;

import ar.edu.uba.fiuba.connect.scheduler.domain.AcademicPeriod;
import ar.edu.uba.fiuba.connect.scheduler.domain.Modality;
import ar.edu.uba.fiuba.connect.scheduler.domain.SectionEntity;
import ar.edu.uba.fiuba.connect.scheduler.domain.SectionScheduleEntity;
import ar.edu.uba.fiuba.connect.scheduler.domain.StudyPlan;
import ar.edu.uba.fiuba.connect.scheduler.domain.Subject;
import ar.edu.uba.fiuba.connect.department.domain.Department;
import ar.edu.uba.fiuba.connect.user.domain.Campus;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.SectionRepository;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.SectionScheduleRepository;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.SubjectRepository;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.parser.ParserProvisorio;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.parser.ParsedScheduleDto;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.parser.ParsedSectionDto;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class OfferParserService {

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
            StudyPlan plan,
            Department defaultDepartment) {
        return parseAndIngestText(
                rawText, period, plan, defaultDepartment, Campus.PASEO_COLON, Modality.PRESENCIAL);
    }

    @Transactional
    public int parseAndIngestText(
            String rawText,
            AcademicPeriod period,
            StudyPlan plan,
            Department defaultDepartment,
            Campus defaultCampus,
            Modality defaultModality) {
        List<ParsedSectionDto> parsedDtos = parser.parseText(rawText, defaultCampus, defaultModality);
        int ingestedSections = 0;

        for (ParsedSectionDto dto : parsedDtos) {
            Subject subject = subjectRepository.findByCodeAndStudyPlan(dto.subjectCode(), plan)
                .orElseGet(() -> subjectRepository.save(
                        new Subject(plan, dto.subjectCode(), dto.subjectName(), defaultDepartment)
                ));

            if (sectionRepository.existsByAcademicPeriodAndSubjectAndCourseCode(
                    period, subject, dto.courseCode())) {
                continue;
            }

            SectionEntity section = new SectionEntity();
            section.setSubject(subject);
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
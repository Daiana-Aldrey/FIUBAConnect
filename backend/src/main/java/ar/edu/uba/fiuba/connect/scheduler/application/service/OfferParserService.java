package ar.edu.uba.fiuba.connect.scheduler.application.service;

import ar.edu.uba.fiuba.connect.scheduler.domain.*;
import ar.edu.uba.fiuba.connect.department.domain.Department;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.AcademicPeriodRepository;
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
        List<ParsedSectionDto> parsedDtos = parser.parseText(rawText);

        for (ParsedSectionDto dto : parsedDtos) {
            Subject subject = subjectRepository.findByCodeAndStudyPlan(dto.subjectCode(), plan)
                .orElseGet(() -> subjectRepository.save(
                        new Subject(plan, dto.subjectCode(), dto.subjectName(), defaultDepartment)
                ));

            SectionEntity section = new SectionEntity();
            section.setSubject(subject);
            section.setAcademicPeriod(period);
            section.setCourseCode(dto.courseCode());
            section.setProfessors(List.of(dto.professors()));
            section.setCapacity(dto.capacity());
            section.setCampus(dto.campus());
            section.setModality(dto.modality().name());

            SectionEntity savedSection = sectionRepository.save(section);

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

        return parsedDtos.size();
    }
}
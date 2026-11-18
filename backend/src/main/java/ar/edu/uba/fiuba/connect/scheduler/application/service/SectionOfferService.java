package ar.edu.uba.fiuba.connect.scheduler.application.service;

import ar.edu.uba.fiuba.connect.scheduler.domain.SectionEntity;
import ar.edu.uba.fiuba.connect.scheduler.domain.SectionScheduleEntity;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.SectionRepository;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.SectionScheduleRepository;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.dto.SectionOfferResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class SectionOfferService {

    private final SectionRepository sectionRepository;
    private final SectionScheduleRepository scheduleRepository;

    public SectionOfferService(
            SectionRepository sectionRepository,
            SectionScheduleRepository scheduleRepository) {
        this.sectionRepository = sectionRepository;
        this.scheduleRepository = scheduleRepository;
    }

    @Transactional(readOnly = true)
    public List<SectionOfferResponse> findAll() {
        List<SectionEntity> sections = sectionRepository.findAllWithSubjectAndProfessors().stream()
                .sorted(Comparator.comparing((SectionEntity section) -> section.getSubject().getName())
                        .thenComparing(SectionEntity::getCourseCode))
                .toList();
        if (sections.isEmpty()) {
            return List.of();
        }

        List<Long> sectionIds = sections.stream().map(SectionEntity::getId).toList();
        Map<Long, List<SectionScheduleEntity>> schedulesBySection = scheduleRepository
                .findAllBySection_IdIn(sectionIds).stream()
                .collect(Collectors.groupingBy(schedule -> schedule.getSection().getId()));

        return sections.stream()
                .map(section -> SectionOfferResponse.from(
                        section, schedulesBySection.getOrDefault(section.getId(), List.of())))
                .toList();
    }
}
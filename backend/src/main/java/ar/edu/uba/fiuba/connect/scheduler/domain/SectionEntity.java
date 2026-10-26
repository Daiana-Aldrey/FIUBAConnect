package ar.edu.uba.fiuba.connect.scheduler.domain;

import ar.edu.uba.fiuba.connect.user.domain.Campus;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "course_sections")
public class SectionEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "subject_id", nullable = false)
    private Subject subject;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "academic_period_id", nullable = false)
    private AcademicPeriod academicPeriod;

    @Column(name = "course_code", nullable = false, length = 30)
    private String courseCode;

    @ElementCollection
    @CollectionTable(name = "section_professors", joinColumns = @JoinColumn(name = "section_id"))
    @Column(name = "professor", nullable = false, length = 150)
    private List<String> professors = new ArrayList<>();

    @Column(nullable = false)
    private Integer capacity;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Campus campus;

    @Column(nullable = false, length = 30)
    private String modality;

    public SectionEntity() {
    }

    public Long getId() { return id; }
    public Subject getSubject() { return subject; }
    public AcademicPeriod getAcademicPeriod() { return academicPeriod; }
    public String getCourseCode() { return courseCode; }
    public List<String> getProfessors() { return professors; }
    public Integer getCapacity() { return capacity; }
    public Campus getCampus() { return campus; }
    public String getModality() { return modality; }

    public void setSubject(Subject subject) { this.subject = subject; }
    public void setAcademicPeriod(AcademicPeriod academicPeriod) { this.academicPeriod = academicPeriod; }
    public void setCourseCode(String courseCode) { this.courseCode = courseCode; }
    public void setProfessors(List<String> professors) { this.professors = professors; }
    public void setCapacity(Integer capacity) { this.capacity = capacity; }
    public void setCampus(Campus campus) { this.campus = campus; }
    public void setModality(String modality) { this.modality = modality; }
}
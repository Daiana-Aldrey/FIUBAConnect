package ar.edu.uba.fiuba.connect.scheduler.domain;

import ar.edu.uba.fiuba.connect.department.domain.Department;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "subjects")
public class Subject {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "study_plan_id", nullable = false)
    private StudyPlan studyPlan;

    @Column(name = "code", nullable = false, length = 20)
    private String code;

    @Column(nullable = false, length = 150)
    private String name;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "department_code", nullable = false)
    private Department department;

    protected Subject() {
    }

    public Subject(StudyPlan studyPlan, String code, String name, Department department) {
        this.studyPlan = studyPlan;
        this.code = code;
        this.name = name;
        this.department = department;
    }

    public Long getId() { return id; }
    public StudyPlan getStudyPlan() { return studyPlan; }
    public String getNumber() { return code; }
    public String getName() { return name; }
    public Department getDepartment() { return department; }

    /** Código completo: "75" + "01" -> "75.01", o el código alfanumérico directo (ej. "TA045"). */
    public String getCode() {
        if (code != null && code.matches("\\d+") && department != null) {
            return department.getCode() + "." + code;
        }
        return code;
    }
}

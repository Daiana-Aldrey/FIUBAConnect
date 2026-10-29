package ar.edu.uba.fiuba.connect.scheduler.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Materia del catálogo de un plan de estudios (tabla única de materias,
 * academic_subjects). Las comisiones (course_sections) y las publicaciones
 * de intercambio referencian esta fila por id.
 *
 * El código es el de la oferta oficial de la facultad cuando existe
 * (ej. "TA048"); si la materia no tiene oferta en el período, conserva un
 * identificador interno del plan (ej. "P23-RL" o el código CBC "62").
 */
@Entity
@Table(name = "academic_subjects")
public class Subject {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "career_code", nullable = false, length = 3)
    private String careerCode;

    @Column(name = "plan_code", nullable = false, length = 20)
    private String planCode;

    @Column(name = "code", nullable = false, length = 20)
    private String code;

    @Column(name = "name", nullable = false, length = 160)
    private String name;

    protected Subject() {
    }

    public Subject(String careerCode, String planCode, String code, String name) {
        this.careerCode = careerCode;
        this.planCode = planCode;
        this.code = code;
        this.name = name;
    }

    public Long getId() { return id; }
    public String getCareerCode() { return careerCode; }
    public String getPlanCode() { return planCode; }
    public String getCode() { return code; }
    public String getName() { return name; }
}

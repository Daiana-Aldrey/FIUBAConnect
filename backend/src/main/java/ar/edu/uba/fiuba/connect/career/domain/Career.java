package ar.edu.uba.fiuba.connect.career.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "careers")
public class Career {

    @Id
    @Column(length = 3)
    private String code;

    @Column(nullable = false, unique = true, length = 150)
    private String name;

    @Column(name = "department_code", nullable = false, length = 2)
    private String departmentCode;

    protected Career() {
    }

    public String getCode() { return code; }
    public String getName() { return name; }
    public String getDepartmentCode() { return departmentCode; }
}

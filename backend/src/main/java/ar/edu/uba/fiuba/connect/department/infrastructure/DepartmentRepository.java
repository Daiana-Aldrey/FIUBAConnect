package ar.edu.uba.fiuba.connect.department.infrastructure;

import ar.edu.uba.fiuba.connect.department.domain.Department;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DepartmentRepository extends JpaRepository<Department, String> {
}

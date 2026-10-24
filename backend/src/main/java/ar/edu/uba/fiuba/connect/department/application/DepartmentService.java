package ar.edu.uba.fiuba.connect.department.application;

import ar.edu.uba.fiuba.connect.department.domain.Department;
import ar.edu.uba.fiuba.connect.department.infrastructure.DepartmentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
public class DepartmentService {

    private final DepartmentRepository departmentRepository;

    public DepartmentService(DepartmentRepository departmentRepository) {
        this.departmentRepository = departmentRepository;
    }

    @Transactional(readOnly = true)
    public Optional<Department> findByCode(String code) {
        return departmentRepository.findById(code);
    }
}

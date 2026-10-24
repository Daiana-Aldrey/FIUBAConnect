package ar.edu.uba.fiuba.connect.career.application;

import ar.edu.uba.fiuba.connect.career.domain.Career;
import ar.edu.uba.fiuba.connect.career.infrastructure.CareerRepository;
import ar.edu.uba.fiuba.connect.department.application.DepartmentService;
import ar.edu.uba.fiuba.connect.department.domain.Department;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Service
public class CareerService {

    private final CareerRepository careerRepository;
    private final DepartmentService departmentService;

    public CareerService(CareerRepository careerRepository, DepartmentService departmentService) {
        this.careerRepository = careerRepository;
        this.departmentService = departmentService;
    }

    @Transactional(readOnly = true)
    public List<Career> findAll() {
        return careerRepository.findAll();
    }

    @Transactional(readOnly = true)
    public Optional<Career> findByCode(String code) {
        return careerRepository.findByCode(code);
    }

    @Transactional(readOnly = true)
    public Optional<Department> findDepartment(String code) {
        return findByCode(code).flatMap(career -> departmentService.findByCode(career.getDepartmentCode()));
    }
}

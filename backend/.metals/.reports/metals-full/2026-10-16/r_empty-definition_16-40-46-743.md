error id: file://<WORKSPACE>/src/main/java/ar/edu/uba/fiuba/connect/department/api/DepartmentController.java:_empty_/ResponseEntity#
file://<WORKSPACE>/src/main/java/ar/edu/uba/fiuba/connect/department/api/DepartmentController.java
empty definition using pc, found symbol in pc: _empty_/ResponseEntity#
semanticdb not found
empty definition using fallback
non-local guesses:

offset: 1386
uri: file://<WORKSPACE>/src/main/java/ar/edu/uba/fiuba/connect/department/api/DepartmentController.java
text:
```scala
package ar.edu.uba.fiuba.connect.department.api;

import ar.edu.uba.fiuba.connect.department.application.DepartmentService;
import ar.edu.uba.fiuba.connect.department.domain.Department;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping("/departments")
@Tag(name = "Departamentos", description = "Departamentos académicos de FIUBA")
public class DepartmentController {

    private final DepartmentService departmentService;

    public DepartmentController(DepartmentService departmentService) {
        this.departmentService = departmentService;
    }

    @GetMapping("/{code}")
    @Operation(summary = "Obtener departamento")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Departamento obtenido"),
            @ApiResponse(responseCode = "302", description = "No autenticado; redirección al login de Google",
                    content = @Content),
            @ApiResponse(responseCode = "404", description = "Departamento inexistente",
                    content = @Content)
    })
    public @@ResponseEntity<DepartmentResponse> getDepartment(@PathVariable String code) {
        return departmentService.findByCode(code)
                .map(department -> ResponseEntity.ok(toResponse(department)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    private DepartmentResponse toResponse(Department department) {
        return new DepartmentResponse(department.getCode(), department.getName());
    }

    public record DepartmentResponse(String code, String name) {
    }
}

```


#### Short summary: 

empty definition using pc, found symbol in pc: _empty_/ResponseEntity#
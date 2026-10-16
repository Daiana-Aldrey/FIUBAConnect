error id: file://<WORKSPACE>/src/main/java/ar/edu/uba/fiuba/connect/career/api/CareerController.java:_empty_/ResponseEntity#notFound#
file://<WORKSPACE>/src/main/java/ar/edu/uba/fiuba/connect/career/api/CareerController.java
empty definition using pc, found symbol in pc: _empty_/ResponseEntity#notFound#
semanticdb not found
empty definition using fallback
non-local guesses:

offset: 2502
uri: file://<WORKSPACE>/src/main/java/ar/edu/uba/fiuba/connect/career/api/CareerController.java
text:
```scala
package ar.edu.uba.fiuba.connect.career.api;

import ar.edu.uba.fiuba.connect.career.application.CareerService;
import ar.edu.uba.fiuba.connect.career.domain.Career;
import ar.edu.uba.fiuba.connect.department.domain.Department;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;

import java.util.List;

@RestController
@RequestMapping("/careers")
@Tag(name = "Carreras", description = "Catálogo de carreras y sus departamentos")
public class CareerController {

    private final CareerService careerService;

    public CareerController(CareerService careerService) {
        this.careerService = careerService;
    }

    @GetMapping
    @Operation(summary = "Listar carreras")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Catálogo de carreras"),
            @ApiResponse(responseCode = "302", description = "No autenticado; redirección al login de Google",
                    content = @Content)
    })
    public List<CareerResponse> getCareers() {
        return careerService.findAll().stream()
                .map(career -> new CareerResponse(career.getCode(), career.getName()))
                .toList();
    }

    @GetMapping("/{code}/department")
    @Operation(summary = "Obtener departamento de una carrera")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Departamento obtenido"),
            @ApiResponse(responseCode = "302", description = "No autenticado; redirección al login de Google",
                    content = @Content),
            @ApiResponse(responseCode = "404", description = "Carrera inexistente",
                    content = @Content  )
    })
    public ResponseEntity<DepartmentResponse> getDepartment(@PathVariable String code) {
        return careerService.findDepartment(code)
                .map(department -> ResponseEntity.ok(new DepartmentResponse(
                        department.getCode(), department.getName())))
                .orElseGet(() -> ResponseEntity.no@@tFound().build());
    }

    public record CareerResponse(String code, String name) {
    }

    public record DepartmentResponse(String code, String name) {
    }
}

```


#### Short summary: 

empty definition using pc, found symbol in pc: _empty_/ResponseEntity#notFound#
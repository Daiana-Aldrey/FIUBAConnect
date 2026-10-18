package ar.edu.uba.fiuba.connect.user.api;

import ar.edu.uba.fiuba.connect.user.domain.Campus;
import ar.edu.uba.fiuba.connect.user.domain.Interest;
import ar.edu.uba.fiuba.connect.user.domain.Shift;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public final class OnboardingDtos {

    private OnboardingDtos() {
    }

    public record CompleteOnboardingRequest(
            @Schema(description = "Intereses elegidos (al menos 2)", example = "[\"DEPORTES\", \"PROYECTOS\"]")
            @NotNull(message = "Los intereses son obligatorios")
            @Size(min = 2, message = "Elegí al menos 2 intereses")
            List<@NotNull Interest> interests,
            @Schema(description = "Sede preferida", example = "PASEO_COLON")
            @NotNull(message = "La sede es obligatoria")
            Campus campus,
            @Schema(description = "Turno preferido", example = "MANANA")
            @NotNull(message = "El turno es obligatorio")
            Shift shift
    ) {
    }
}

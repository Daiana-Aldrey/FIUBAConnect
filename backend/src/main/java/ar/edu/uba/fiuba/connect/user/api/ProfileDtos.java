package ar.edu.uba.fiuba.connect.user.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

public final class ProfileDtos {

    private ProfileDtos() {
    }

    public record UpdateProfileRequest(
        @Schema(description = "Padrón del estudiante", example = "104522")
        String padron,

        @Schema(description = "Nombre del estudiante", example = "Ada")
        @NotBlank(message = "El nombre es obligatorio")
        @Size(min = 3, max = 30, message = "El nombre debe tener entre 3 y 30 caracteres")
        String firstName,

        @Schema(description = "Apellido del estudiante", example = "Lovelace")
        @NotBlank(message = "El apellido es obligatorio")
        @Size(min = 3, max = 30, message = "El apellido debe tener entre 3 y 30 caracteres")
        String lastName,

        @Schema(description = "Código de la carrera", example = "036")
        @NotBlank(message = "La carrera es obligatoria")
        String careerCode,

        @Schema(description = "Teléfono de contacto", example = "+5491112345678")
        @Size(max = 18, message = "El teléfono no puede superar los 18 caracteres")
        String phone,

        @Schema(description = "Descripción personal", example = "Estudiante de informática")
        @Size(max = 300, message = "La descripción no puede superar los 300 caracteres")
        String bio
        ) {
}

    public record ProfileResponse(
            @Schema(description = "Correo institucional, no editable", example = "alumno@fi.uba.ar")
            String institutionalEmail,
            @Schema(description = "Padrón, no editable", example = "123456")
            String padron,
            String firstName,
            String lastName,
            CareerResponse career,
            String phone,
            String bio,
            @Schema(description = "URL o ruta de la foto de perfil/avatar", example = "https://api.dicebear.com/9.x/bottts/svg?seed=Ada")
            String avatarUrl
    ) {
    }

    public record UpdateAvatarRequest(
            @Schema(description = "URL o ruta de la foto de perfil/avatar", example = "https://api.dicebear.com/9.x/bottts/svg?seed=Ada")
            @NotBlank(message = "La URL del avatar no puede estar vacía")
            String avatarUrl
    ) {
    }

    public record UpdateAvatarResponse(
            String message,
            String avatarUrl
    ) {
    }

    public record CareerResponse(String code, String name) {
    }

    public record SocialNetworkResponse(
            @Schema(example = "GitHub") String name,
            @Schema(example = "https://github.com/usuario") String link) {
    }

    public record UpdateProfileResponse(String message, ProfileResponse profile) {
    }

    public record ValidationError(String field, String message) {
    }

    public record ValidationErrors(List<ValidationError> errors) {
    }
}
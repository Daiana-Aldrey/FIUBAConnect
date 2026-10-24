package ar.edu.uba.fiuba.connect.user.api;

import ar.edu.uba.fiuba.connect.user.application.PersonalDataService;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping("/users")
@Tag(name = "Perfil de usuario", description = "Datos personales del usuario autenticado")
public class UserProfileController {

    private final PersonalDataService personalDataService;

    public UserProfileController(PersonalDataService personalDataService) {
        this.personalDataService = personalDataService;
    }

    @GetMapping("/me")
    @Operation(summary = "Obtener mi perfil")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Perfil obtenido"),
            @ApiResponse(responseCode = "302", description = "No autenticado; redirección al login de Google",
                    content = @Content),
            @ApiResponse(responseCode = "404", description = "Datos personales no encontrados",
                    content = @Content)
    })
    public ProfileDtos.ProfileResponse getProfile(@AuthenticationPrincipal OidcUser user) {
        return personalDataService.getProfile(user.getSubject());
    }

    @PutMapping("/me")
    @Operation(summary = "Actualizar mi perfil",
            description = "Actualiza nombre, apellido, carrera, teléfono y descripción. El correo y padrón son de solo lectura.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Perfil guardado correctamente"),
            @ApiResponse(responseCode = "400", description = "Datos inválidos",
                    content = @Content),
            @ApiResponse(responseCode = "302", description = "No autenticado; redirección al login de Google",
                    content = @Content)
    })
    public ProfileDtos.UpdateProfileResponse updateProfile(
            @AuthenticationPrincipal OidcUser user,
            @Valid @RequestBody ProfileDtos.UpdateProfileRequest request) {
        ProfileDtos.ProfileResponse profile =
                personalDataService.updateProfile(user.getSubject(), request);
        return new ProfileDtos.UpdateProfileResponse("Datos personales guardados correctamente", profile);
    }

    @PatchMapping("/me/avatar")
    @Operation(summary = "Actualizar URL del avatar",
            description = "Guarda la URL del avatar del usuario (por ejemplo, elegida desde DiceBear).")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Avatar actualizado correctamente"),
            @ApiResponse(responseCode = "400", description = "Datos del avatar inválidos",
                    content = @Content),
            @ApiResponse(responseCode = "302", description = "No autenticado; redirección al login de Google",
                    content = @Content)
    })
    public ProfileDtos.UpdateAvatarResponse updateAvatarUrl(
            @AuthenticationPrincipal OidcUser user,
            @Valid @RequestBody ProfileDtos.UpdateAvatarRequest request) {
        return personalDataService.updateAvatarUrl(user.getSubject(), request.avatarUrl());
    }

    @PostMapping(value = "/me/avatar/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Subir imagen de avatar",
            description = "Sube un archivo de imagen desde el dispositivo y lo establece como avatar del usuario.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Imagen subida y avatar actualizado correctamente"),
            @ApiResponse(responseCode = "400", description = "El archivo no es válido o está vacío",
                    content = @Content),
            @ApiResponse(responseCode = "302", description = "No autenticado; redirección al login de Google",
                    content = @Content)
    })
    public ProfileDtos.UpdateAvatarResponse uploadCustomAvatar(
            @AuthenticationPrincipal OidcUser user,
            @RequestParam("file") MultipartFile file) {
        return personalDataService.uploadCustomAvatar(user.getSubject(), file);
    }

    @GetMapping("/me/career")
    @Operation(summary = "Obtener mi carrera")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Carrera obtenida"),
            @ApiResponse(responseCode = "302", description = "No autenticado; redirección al login de Google",
                    content = @Content),
            @ApiResponse(responseCode = "404", description = "El usuario no tiene carrera configurada",
                    content = @Content)
    })
    public ResponseEntity<ProfileDtos.CareerResponse> getOwnCareer(@AuthenticationPrincipal OidcUser user) {
        return ResponseEntity.of(java.util.Optional.ofNullable(
                personalDataService.getProfile(user.getSubject()).career()));
    }


    @PutMapping("/me/s_nets")
    @Operation(summary = "Guardar mis redes sociales",
            description = "Reemplaza la lista de redes sociales; enviar [] para eliminarlas")
    public java.util.List<ProfileDtos.SocialNetworkResponse> updateSocialNetworks(
            @AuthenticationPrincipal OidcUser user,
            @RequestBody java.util.List<ProfileDtos.SocialNetworkResponse> networks) {
        return personalDataService.updateSocialNetworks(user.getSubject(), networks);
    }

    @GetMapping("/me/s_nets")
    @Operation(summary = "Obtener mis redes sociales")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Listado de redes sociales"),
            @ApiResponse(responseCode = "302", description = "No autenticado; redirección al login de Google",
                    content = @Content)
    })
    public java.util.List<ProfileDtos.SocialNetworkResponse> getOwnSocialNetworks(
            @AuthenticationPrincipal OidcUser user) {
        return personalDataService.getSocialNetworks(user.getSubject());
    }
}
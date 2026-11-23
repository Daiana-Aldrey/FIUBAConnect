package ar.edu.uba.fiuba.connect.user.application;

import ar.edu.uba.fiuba.connect.user.api.ProfileDtos;
import ar.edu.uba.fiuba.connect.user.domain.PersonalData;
import ar.edu.uba.fiuba.connect.user.domain.SocialNetwork;
import ar.edu.uba.fiuba.connect.user.domain.User;
import ar.edu.uba.fiuba.connect.career.application.CareerService;
import ar.edu.uba.fiuba.connect.career.domain.Career;
import ar.edu.uba.fiuba.connect.storage.ImageOptimizerService;
import ar.edu.uba.fiuba.connect.storage.StorageService;
import ar.edu.uba.fiuba.connect.user.infrastructure.PersonalDataRepository;
import ar.edu.uba.fiuba.connect.user.infrastructure.SocialNetworkRepository;
import ar.edu.uba.fiuba.connect.user.infrastructure.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

@Service
public class PersonalDataService {

    private final UserRepository userRepository;
    private final PersonalDataRepository personalDataRepository;
    private final CareerService careerService;
    private final SocialNetworkRepository socialNetworkRepository;
    private final StorageService storageService;
    private final ImageOptimizerService imageOptimizerService;

    public PersonalDataService(UserRepository userRepository,
                               PersonalDataRepository personalDataRepository,
                               CareerService careerService,
                               SocialNetworkRepository socialNetworkRepository,
                               StorageService storageService,
                               ImageOptimizerService imageOptimizerService) {
        this.userRepository = userRepository;
        this.personalDataRepository = personalDataRepository;
        this.careerService = careerService;
        this.socialNetworkRepository = socialNetworkRepository;
        this.storageService = storageService;
        this.imageOptimizerService = imageOptimizerService;
    }

    @Transactional(readOnly = true)
    public java.util.List<ProfileDtos.SocialNetworkResponse> getSocialNetworks(String googleId) {
        PersonalData data = getOrCreate(googleId);
        return socialNetworkRepository.findAllByPersonalDataId(data.getId()).stream()
                .map(network -> new ProfileDtos.SocialNetworkResponse(network.getName(), network.getUrl()))
                .toList();
    }

    @Transactional
    public ProfileDtos.ProfileResponse getProfile(String googleId) {
        return toResponse(getOrCreate(googleId));
    }

    @Transactional
    public ProfileDtos.ProfileResponse updateProfile(String googleId, ProfileDtos.UpdateProfileRequest request) {
        PersonalData data = getOrCreate(googleId);
        String careerCode = request.careerCode().trim();
        Career career = careerService.findByCode(careerCode)
                .orElseThrow(() -> new ProfileValidationException(
                        "careerCode", "La carrera seleccionada no está disponible"));

        if (data.getPadron() == null || data.getPadron().isBlank()) {
            if (request.padron() == null || request.padron().isBlank()) {
                throw new ProfileValidationException("padron", "El padrón es obligatorio");
            }
            data.setPadron(request.padron().trim());
        }

        data.update(request.firstName(), request.lastName(), careerCode, request.phone(), request.bio());
        return toResponse(data, new ProfileDtos.CareerResponse(career.getCode(), career.getName()));
    }

    @Transactional
    public java.util.List<ProfileDtos.SocialNetworkResponse> updateSocialNetworks(
            String googleId, java.util.List<ProfileDtos.SocialNetworkResponse> networks) {

        if (networks == null || networks.size() > 10) {
            throw new ProfileValidationException(
                    "socialNetworks", "Se permiten hasta 10 redes sociales");
        }

        PersonalData data = getOrCreate(googleId);
        java.util.Set<String> names = new java.util.HashSet<>();
        java.util.List<SocialNetwork> updated = new java.util.ArrayList<>();

        for (ProfileDtos.SocialNetworkResponse item : networks) {
            if (item == null || item.name() == null || item.link() == null) {
                throw new ProfileValidationException(
                        "socialNetworks", "Cada red necesita un nombre y un enlace");
            }

            String name = item.name().trim();
            String url = item.link().trim();

            if (name.isEmpty() || name.length() > 50) {
                throw new ProfileValidationException(
                        "socialNetworks", "El nombre de la red debe tener entre 1 y 50 caracteres");
            }

            if (url.isEmpty() || url.length() > 500) {
                throw new ProfileValidationException(
                        "socialNetworks", "El enlace debe tener entre 1 y 500 caracteres");
            }

            java.net.URI uri;
            try {
                uri = java.net.URI.create(url);
            } catch (IllegalArgumentException exception) {
                throw new ProfileValidationException(
                        "socialNetworks", "Ingresá un enlace válido");
            }

            if (!(uri.getScheme() != null &&
                    (uri.getScheme().equalsIgnoreCase("https") ||
                     uri.getScheme().equalsIgnoreCase("http"))) ||
                    uri.getHost() == null) {
                throw new ProfileValidationException(
                        "socialNetworks", "El enlace debe comenzar con http:// o https://");
            }

            if (!names.add(name.toLowerCase(java.util.Locale.ROOT))) {
                throw new ProfileValidationException(
                        "socialNetworks", "No podés repetir una red social");
            }

            updated.add(SocialNetwork.create(data, name, url));
        }

        socialNetworkRepository.deleteAll(
                socialNetworkRepository.findAllByPersonalDataId(data.getId()));
        socialNetworkRepository.flush();
        socialNetworkRepository.saveAll(updated);

        return updated.stream()
                .map(network -> new ProfileDtos.SocialNetworkResponse(
                        network.getName(), network.getUrl()))
                .toList();
    }

    @Transactional
    public ProfileDtos.UpdateAvatarResponse updateAvatarUrl(String googleId, String avatarUrl) {
        if (avatarUrl == null || avatarUrl.isBlank()) {
            throw new ProfileValidationException(
                    "avatarUrl", "La URL del avatar no puede estar vacía");
        }
        boolean isDiceBear = avatarUrl.startsWith("https://api.dicebear.com/9.x/");
        boolean isInternal = avatarUrl.startsWith("avatars/");
        if (!isDiceBear && !isInternal) {
            throw new ProfileValidationException(
                    "avatarUrl", "La URL del avatar no es válida");
        }
        int updated = personalDataRepository.updateAvatarUrlByGoogleId(googleId, avatarUrl);
        if (updated == 0) {
            PersonalData data = getOrCreate(googleId);
            data.setAvatarUrl(avatarUrl);
        }
        return new ProfileDtos.UpdateAvatarResponse("Avatar actualizado correctamente", avatarUrl);
    }

    @Transactional
    public ProfileDtos.UpdateAvatarResponse uploadCustomAvatar(String googleId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("El archivo no puede estar vacío");
        }

        try {
            ImageOptimizerService.ProcessedFile processed = imageOptimizerService.processAvatar(file);
            PersonalData data = getOrCreateWithUser(googleId);
            String fileKey = "avatars/user_" + data.getUser().getId() + "." + processed.extension();

            storageService.uploadFile(fileKey, processed.inputStream(), processed.sizeBytes(), processed.contentType());
            data.setAvatarUrl(fileKey);
            return new ProfileDtos.UpdateAvatarResponse("Avatar actualizado correctamente", fileKey);
        } catch (IOException e) {
            throw new IllegalStateException("Error al procesar o guardar la imagen del avatar", e);
        }
    }

    private PersonalData getOrCreate(String googleId) {
        return personalDataRepository.findByUserGoogleId(googleId)
                .orElseGet(() -> createPersonalDataForUser(googleId));
    }

    private PersonalData getOrCreateWithUser(String googleId) {
        return personalDataRepository.findWithUserByUserGoogleId(googleId)
                .orElseGet(() -> createPersonalDataForUser(googleId));
    }

    private PersonalData createPersonalDataForUser(String googleId) {
        User user = userRepository.findByGoogleId(googleId)
                .orElseThrow(() -> new IllegalStateException("No existe el usuario autenticado"));
        return personalDataRepository.save(PersonalData.create(user, null, null, null));
    }

    private ProfileDtos.ProfileResponse toResponse(PersonalData data) {
        ProfileDtos.CareerResponse career = data.getCareerCode() == null
                ? null
                : careerService.findByCode(data.getCareerCode())
                        .map(value -> new ProfileDtos.CareerResponse(value.getCode(), value.getName()))
                        .orElse(null);
        return toResponse(data, career);
    }

    private ProfileDtos.ProfileResponse toResponse(PersonalData data, ProfileDtos.CareerResponse career) {
        return new ProfileDtos.ProfileResponse(
                data.getInstitutionalEmail(),
                data.getPadron(),
                data.getFirstName(),
                data.getLastName(),
                career,
                data.getPhone(),
                data.getBio(),
                data.getAvatarUrl()
        );
    }
}
package ar.edu.uba.fiuba.connect.user.application;

import ar.edu.uba.fiuba.connect.user.api.ProfileDtos;
import ar.edu.uba.fiuba.connect.user.domain.PersonalData;
import ar.edu.uba.fiuba.connect.user.domain.User;
import ar.edu.uba.fiuba.connect.career.application.CareerService;
import ar.edu.uba.fiuba.connect.user.infrastructure.FileStorageService;
import ar.edu.uba.fiuba.connect.user.infrastructure.PersonalDataRepository;
import ar.edu.uba.fiuba.connect.user.infrastructure.SocialNetworkRepository;
import ar.edu.uba.fiuba.connect.user.infrastructure.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class PersonalDataService {

    private final UserRepository userRepository;
    private final PersonalDataRepository personalDataRepository;
    private final CareerService careerService;
    private final SocialNetworkRepository socialNetworkRepository;
    private final FileStorageService fileStorageService;

    public PersonalDataService(UserRepository userRepository,
                               PersonalDataRepository personalDataRepository,
                               CareerService careerService,
                               SocialNetworkRepository socialNetworkRepository,
                               FileStorageService fileStorageService) {
        this.userRepository = userRepository;
        this.personalDataRepository = personalDataRepository;
        this.careerService = careerService;
        this.socialNetworkRepository = socialNetworkRepository;
        this.fileStorageService = fileStorageService;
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
        careerService.findByCode(careerCode)
                .orElseThrow(() -> new ProfileValidationException(
                        "careerCode", "La carrera seleccionada no está disponible"));

        data.update(request.firstName(), request.lastName(), careerCode, request.phone(), request.bio());
        return toResponse(data);
    }

    @Transactional
    public ProfileDtos.UpdateAvatarResponse updateAvatarUrl(String googleId, String avatarUrl) {
        PersonalData data = getOrCreate(googleId);
        data.setAvatarUrl(avatarUrl);
        return new ProfileDtos.UpdateAvatarResponse("Avatar actualizado correctamente", avatarUrl);
    }

    @Transactional
    public ProfileDtos.UpdateAvatarResponse uploadCustomAvatar(String googleId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("El archivo no puede estar vacío");
        }
        String avatarUrl = fileStorageService.storeFile(file, googleId);
        return updateAvatarUrl(googleId, avatarUrl);
    }

    private PersonalData getOrCreate(String googleId) {
        User user = userRepository.findByGoogleId(googleId)
                .orElseThrow(() -> new IllegalStateException("No existe el usuario autenticado"));

        return personalDataRepository.findByUserId(user.getId())
                .orElseGet(() -> personalDataRepository.save(PersonalData.create(user, null)));
    }

    private ProfileDtos.ProfileResponse toResponse(PersonalData data) {
        ProfileDtos.CareerResponse career = data.getCareerCode() == null
                ? null
                : careerService.findByCode(data.getCareerCode())
                        .map(value -> new ProfileDtos.CareerResponse(value.getCode(), value.getName()))
                        .orElse(null);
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
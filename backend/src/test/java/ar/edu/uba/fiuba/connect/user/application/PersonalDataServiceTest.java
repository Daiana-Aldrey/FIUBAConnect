package ar.edu.uba.fiuba.connect.user.application;

import ar.edu.uba.fiuba.connect.career.application.CareerService;
import ar.edu.uba.fiuba.connect.career.domain.Career;
import ar.edu.uba.fiuba.connect.storage.ImageOptimizerService;
import ar.edu.uba.fiuba.connect.storage.StorageService;
import ar.edu.uba.fiuba.connect.user.api.ProfileDtos;
import ar.edu.uba.fiuba.connect.user.domain.PersonalData;
import ar.edu.uba.fiuba.connect.user.domain.User;
import ar.edu.uba.fiuba.connect.user.infrastructure.PersonalDataRepository;
import ar.edu.uba.fiuba.connect.user.infrastructure.SocialNetworkRepository;
import ar.edu.uba.fiuba.connect.user.infrastructure.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayInputStream;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PersonalDataServiceTest {

    @Mock private UserRepository userRepository;
    @Mock private PersonalDataRepository personalDataRepository;
    @Mock private CareerService careerService;
    @Mock private SocialNetworkRepository socialNetworkRepository;
    @Mock private StorageService storageService;
    @Mock private ImageOptimizerService imageOptimizerService;

    private PersonalDataService service;

    @BeforeEach
    void setUp() {
        service = new PersonalDataService(
                userRepository,
                personalDataRepository,
                careerService,
                socialNetworkRepository,
                storageService,
                imageOptimizerService
        );
    }

    @Test
    void updateAvatarUrlUsesSingleUpdateWhenPersonalDataExists() {
        String url = "https://api.dicebear.com/9.x/avataaars/svg?seed=user_1";
        when(personalDataRepository.updateAvatarUrlByGoogleId("g-123", url)).thenReturn(1);

        ProfileDtos.UpdateAvatarResponse response = service.updateAvatarUrl("g-123", url);

        assertEquals(url, response.avatarUrl());
        verify(personalDataRepository).updateAvatarUrlByGoogleId("g-123", url);
        verify(personalDataRepository, never()).findByUserGoogleId(any());
        verifyNoInteractions(userRepository);
    }

    @Test
    void updateAvatarUrlFallsBackToGetOrCreateWhenNoPersonalDataRowUpdated() {
        String url = "https://api.dicebear.com/9.x/bottts/svg?seed=user_2";
        User user = User.register("g-123", "test@fi.uba.ar", "Ada", "Lovelace");
        PersonalData data = user.getPersonalData();
        when(personalDataRepository.updateAvatarUrlByGoogleId("g-123", url)).thenReturn(0);
        when(personalDataRepository.findByUserGoogleId("g-123")).thenReturn(Optional.empty());
        when(userRepository.findByGoogleId("g-123")).thenReturn(Optional.of(user));
        when(personalDataRepository.save(any(PersonalData.class))).thenReturn(data);

        ProfileDtos.UpdateAvatarResponse response = service.updateAvatarUrl("g-123", url);

        assertEquals(url, response.avatarUrl());
        assertEquals(url, data.getAvatarUrl());
    }

    @Test
    void updateAvatarUrlRejectsInvalidUrlWithoutQueryingDatabase() {
        assertThrows(ProfileValidationException.class,
                () -> service.updateAvatarUrl("g-123", "https://evil.example.com/avatar.png"));
        assertThrows(ProfileValidationException.class,
                () -> service.updateAvatarUrl("g-123", "   "));

        verifyNoInteractions(personalDataRepository, userRepository);
    }

    @Test
    void uploadCustomAvatarFetchesUserAndPersonalDataInSingleQuery() throws Exception {
        User user = User.register("g-123", "test@fi.uba.ar", "Ada", "Lovelace");
        ReflectionTestUtils.setField(user, "id", 42L);
        PersonalData data = user.getPersonalData();

        MockMultipartFile file = new MockMultipartFile("file", "avatar.png", "image/png", new byte[]{1, 2, 3});
        byte[] optimizedBytes = new byte[]{4, 5};
        when(imageOptimizerService.processAvatar(file)).thenReturn(
                new ImageOptimizerService.ProcessedFile(
                        new ByteArrayInputStream(optimizedBytes), optimizedBytes.length, "image/jpeg", "jpg"));
        when(personalDataRepository.findWithUserByUserGoogleId("g-123")).thenReturn(Optional.of(data));

        ProfileDtos.UpdateAvatarResponse response = service.uploadCustomAvatar("g-123", file);

        assertEquals("avatars/user_42.jpg", response.avatarUrl());
        assertEquals("avatars/user_42.jpg", data.getAvatarUrl());
        verify(storageService).uploadFile(eq("avatars/user_42.jpg"), any(), eq(2L), eq("image/jpeg"));
        verify(personalDataRepository).findWithUserByUserGoogleId("g-123");
        verify(personalDataRepository, never()).updateAvatarUrlByGoogleId(any(), any());
        verifyNoInteractions(userRepository);
    }

    @Test
    void getProfileQueriesPersonalDataDirectlyByGoogleId() {
        User user = User.register("g-123", "test@fi.uba.ar", "Ada", "Lovelace");
        PersonalData data = user.getPersonalData();
        data.update("Ada", "Lovelace", "036", null, null);
        data.setAvatarUrl("avatars/user_42.jpg");

        Career career = mock(Career.class);
        when(career.getCode()).thenReturn("036");
        when(career.getName()).thenReturn("Ingeniería Informática");
        when(personalDataRepository.findByUserGoogleId("g-123")).thenReturn(Optional.of(data));
        when(careerService.findByCode("036")).thenReturn(Optional.of(career));

        ProfileDtos.ProfileResponse profile = service.getProfile("g-123");

        assertEquals("avatars/user_42.jpg", profile.avatarUrl());
        assertEquals("036", profile.career().code());
        verify(personalDataRepository).findByUserGoogleId("g-123");
        verifyNoInteractions(userRepository);
    }

    @Test
    void updateProfileRequiresPadronWhenNotYetSaved() {
        User user = User.register("g-123", "test@fi.uba.ar", "Ada", "Lovelace");
        PersonalData data = user.getPersonalData();
        Career career = mock(Career.class);
        when(personalDataRepository.findByUserGoogleId("g-123")).thenReturn(Optional.of(data));
        when(careerService.findByCode("036")).thenReturn(Optional.of(career));

        ProfileDtos.UpdateProfileRequest req = new ProfileDtos.UpdateProfileRequest(
                "   ", "Ada", "Lovelace", "036", null, null);

        ProfileValidationException ex = assertThrows(
                ProfileValidationException.class,
                () -> service.updateProfile("g-123", req)
        );
        assertEquals("padron", ex.getField());
    }
}

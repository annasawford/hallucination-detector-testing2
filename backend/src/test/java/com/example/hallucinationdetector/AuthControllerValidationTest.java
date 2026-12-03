package com.example.hallucinationdetector;

import com.example.hallucinationdetector.controller.AuthController;
import com.example.hallucinationdetector.evaluation.FeverEvaluationService;
import com.example.hallucinationdetector.model.AppUser;
import com.example.hallucinationdetector.repository.AppUserRepository;
import com.example.hallucinationdetector.repository.ClaimResultRepository;
import com.example.hallucinationdetector.repository.SavedQueryRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.ui.ExtendedModelMap;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Checks input boundaries before persistence, including BCrypt's UTF-8 byte limit. */
class AuthControllerValidationTest {

    private AppUserRepository users;
    private BCryptPasswordEncoder passwords;
    private AuthController controller;
    private ExtendedModelMap model;

    @BeforeEach
    void setup() {

        users = mock(AppUserRepository.class);

        // Use real hashing to prove boundary inputs are accepted by BCrypt itself.
        passwords = spy(new BCryptPasswordEncoder(4));

        controller = new AuthController(
                users,
                mock(SavedQueryRepository.class),
                mock(ClaimResultRepository.class),
                passwords,
                mock(FeverEvaluationService.class));

        model = new ExtendedModelMap();
    }

    @Test
    void oversizedUsernameIsRejectedBeforeHashingOrSaving() {

        assertRejected(
                "u".repeat(256),
                "ValidPassword2026!",
                "Usernames cannot exceed 255 characters.");
    }

    @Test
    void oversizedAsciiPasswordIsRejectedBeforeHashingOrSaving() {

        assertRejected(
                "student",
                "a".repeat(73),
                "Password is too long. Please use a shorter password.");
    }

    @Test
    void utf8ByteLimitIsEnforcedEvenWhenCharacterCountFitsTheForm() {

        // 37 characters but 74 UTF-8 bytes.
        assertRejected(
                "student",
                "\u00e9".repeat(37),
                "Password is too long. Please use a shorter password.");
    }

    @Test
    void exactUsernameAndAsciiPasswordBoundariesCanRegister() {

        assertAccepted(
                "u".repeat(255),
                "a".repeat(72));
    }

    @Test
    void utf8PasswordAtExactly72BytesCanRegister() {

        assertAccepted(
                "student",
                "\u00e9".repeat(36));
    }

    @Test
    void ordinaryRegistrationStillHashesAndSavesThePassword() {

        assertAccepted(
                "student",
                "ValidPassword2026!");
    }

    private void assertRejected(
            String username, String password, String error) {

        assertEquals("Html/register",
                controller.register(
                        username, password, password, model));

        assertEquals(error, model.get("error"));

        verifyNoInteractions(users, passwords);
    }

    private void assertAccepted(
            String username, String password) {

        assertEquals("redirect:/login",
                controller.register(
                        username, password, password, model));

        ArgumentCaptor<AppUser> saved =
                ArgumentCaptor.forClass(AppUser.class);

        verify(users).save(saved.capture());

        assertEquals(username,
                saved.getValue().getUsername());

        assertEquals("USER",
                saved.getValue().getRole());

        assertNotEquals(password,
                saved.getValue().getPasswordHash());

        assertTrue(passwords.matches(
                password, saved.getValue().getPasswordHash()));

        assertFalse(model.containsAttribute("error"));
    }
}

package com.example.hallucinationdetector;

import com.example.hallucinationdetector.claim.ClaimExtractor;
import com.example.hallucinationdetector.controller.QuestionController;
import com.example.hallucinationdetector.llm.LLMClient;
import com.example.hallucinationdetector.model.AppUser;
import com.example.hallucinationdetector.repository.AppUserRepository;
import com.example.hallucinationdetector.service.TestModeService;
import com.example.hallucinationdetector.verification.ClaimVerifier;
import com.example.hallucinationdetector.verification.VerifiedClaim;
import com.example.hallucinationdetector.verification.VerificationSummary;
import com.example.hallucinationdetector.verification.VerificationHistoryService;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.security.core.Authentication;
import org.springframework.ui.ExtendedModelMap;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class QuestionControllerTest {

    private LLMClient llm;
    private ClaimVerifier verifier;
    private AppUserRepository users;
    private VerificationHistoryService history;
    private TestModeService testMode;
    private Authentication authentication;
    private QuestionController controller;
    private ExtendedModelMap model;
    private AppUser user;

    private static final String QUESTION =
            "What is Java?";

    private static final String ANSWER =
            "Java was first released in 1995.";

    @BeforeEach
    void setup() {

        llm = mock(LLMClient.class);
        verifier = mock(ClaimVerifier.class);
        users = mock(AppUserRepository.class);
        history = mock(VerificationHistoryService.class);
        authentication = mock(Authentication.class);

        testMode = new TestModeService(false);

        model = new ExtendedModelMap();

        user = new AppUser(
                "testuser", "testpassword", "USER");

        when(authentication.isAuthenticated())
                .thenReturn(true);

        when(authentication.getName())
                .thenReturn("testuser");

        when(users.findByUsername("testuser"))
                .thenReturn(Optional.of(user));

        when(history.save(
                anyString(), anyString(), eq(user), anyList()))
                .thenReturn(true);

        controller = new QuestionController(
                llm,
                new ClaimExtractor(),
                verifier,
                users,
                history,
                testMode);
    }

    // Tests whether Manual Mode verifies and saves a submitted answer.
    @Test
    void manualModeUsesFactChecker() {

        List<VerifiedClaim> claims = supportedClaims();

        when(verifier.verifyWithFactChecker(
                QUESTION, List.of(ANSWER)))
                .thenReturn(claims);

        String page = controller.submit(
                QUESTION, "manual", ANSWER,
                model, authentication);

        assertEquals("Html/results", page);

        assertEquals(ANSWER, model.get("answer"));

        assertEquals(true, model.get("manualMode"));

        assertEquals("FactChecker - Wikipedia",
                model.get("verificationMethod"));

        VerificationSummary summary =
                (VerificationSummary) model.get("summary");

        assertEquals(1, summary.getSupported());

        assertEquals(100.0,
                summary.getAccuracyScore(), 0.0001);

        verifyNoInteractions(llm);

        verify(verifier, never())
                .verify(anyString(), anyList());

        verify(history).save(
                QUESTION, ANSWER, user, claims);
    }

    // Tests whether normal Generate Mode still uses Gemini.
    @Test
    void generateModeUsesGemini() {

        when(llm.askLLM(anyString()))
                .thenReturn(ANSWER);

        when(verifier.verify(
                QUESTION, List.of(ANSWER)))
                .thenReturn(supportedClaims());

        String page = controller.submit(
                QUESTION, "generate", "",
                model, authentication);

        assertEquals("Html/results", page);

        assertEquals(ANSWER, model.get("answer"));

        assertEquals("Gemini - Wikipedia",
                model.get("verificationMethod"));

        verify(llm).askLLM(anyString());

        verify(verifier, never())
                .verifyWithFactChecker(anyString(), anyList());
    }

    // Tests automatic switching to Manual Mode when Gemini fails.
    @Test
    void geminiFailureSwitchesToManualMode() {

        when(llm.askLLM(anyString()))
                .thenReturn("Error: Gemini is unavailable.");

        String page = controller.submit(
                QUESTION, "generate", "",
                model, authentication);

        assertEquals("Html/index", page);

        assertEquals("manual", model.get("mode"));

        assertEquals(QUESTION, model.get("question"));

        assertTrue(model.get("formError").toString()
                .contains("Gemini is currently unavailable"));

        verifyNoInteractions(verifier);
        verifyNoInteractions(history);
    }

    // Tests FactChecker fallback if Gemini fails during verification.
    @Test
    void failedGeminiVerificationUsesFactChecker() {

        when(llm.askLLM(anyString()))
                .thenReturn(ANSWER);

        when(verifier.verify(
                QUESTION, List.of(ANSWER)))
                .thenReturn(List.of(new VerifiedClaim(
                        ANSWER,
                        "Unchecked",
                        null,
                        "Gemini verification failed.",
                        0.0)));

        when(verifier.verifyWithFactChecker(
                QUESTION, List.of(ANSWER)))
                .thenReturn(supportedClaims());

        String page = controller.submit(
                QUESTION, "generate", "",
                model, authentication);

        assertEquals("Html/results", page);

        assertEquals(ANSWER, model.get("answer"));

        assertEquals("FactChecker - Wikipedia",
                model.get("verificationMethod"));

        assertTrue(model.get("modeNotice").toString()
                .contains("FactChecker"));

        verify(verifier).verifyWithFactChecker(
                QUESTION, List.of(ANSWER));

        verify(history).save(
                eq(QUESTION), eq(ANSWER),
                eq(user), anyList());
    }

    // Tests whether empty manual answers are rejected.
    @Test
    void emptyManualAnswerIsRejected() {

        String page = controller.submit(
                QUESTION, "manual", "",
                model, authentication);

        assertEquals("Html/index", page);

        assertTrue(model.get("formError").toString()
                .contains("Please enter an AI-generated answer"));

        verifyNoInteractions(llm);
        verifyNoInteractions(verifier);
        verifyNoInteractions(history);
    }

    // Tests whether oversized manual answers are rejected.
    @Test
    void oversizedManualAnswerIsRejected() {

        String oversizedAnswer =
                "a".repeat(10001);

        String page = controller.submit(
                QUESTION, "manual", oversizedAnswer,
                model, authentication);

        assertEquals("Html/index", page);

        assertTrue(model.get("formError").toString()
                .contains("10000 characters"));

        verifyNoInteractions(llm);
        verifyNoInteractions(verifier);
        verifyNoInteractions(history);
    }

    // Tests whether the original Offline Test Mode still works.
    @Test
    void offlineTestModeStillWorks() {

        testMode.setEnabled(true);

        String page = controller.submit(
                QUESTION, "generate", "",
                model, authentication);

        assertEquals("Html/results", page);

        assertEquals(true, model.get("testMode"));

        assertEquals("FactChecker - Local Evidence",
                model.get("verificationMethod"));

        assertTrue(model.get("answer").toString()
                .startsWith("[OFFLINE TEST MODE"));

        VerificationSummary summary =
                (VerificationSummary) model.get("summary");

        assertEquals(50.0,
                summary.getHallucinationScore(), 0.0001);

        assertEquals(50.0,
                summary.getAccuracyScore(), 0.0001);

        assertEquals(200.0 / 3,
                summary.getVerificationCoverage(), 0.0001);

        verifyNoInteractions(llm);
        verifyNoInteractions(verifier);
    }

    // Creates sample verification results for controller testing.
    private List<VerifiedClaim> supportedClaims() {

        return List.of(new VerifiedClaim(
                ANSWER,
                "Supported",
                "https://en.wikipedia.org/wiki/Java_(programming_language)",
                "Matching Wikipedia evidence.",
                0.0));
    }
}

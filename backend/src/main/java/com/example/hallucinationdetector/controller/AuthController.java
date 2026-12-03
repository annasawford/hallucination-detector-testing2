package com.example.hallucinationdetector.controller;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.example.hallucinationdetector.model.AppUser;
import com.example.hallucinationdetector.repository.AppUserRepository;
import com.example.hallucinationdetector.repository.SavedQueryRepository;
import com.example.hallucinationdetector.repository.ClaimResultRepository;
import com.example.hallucinationdetector.evaluation.FeverEvaluationService;
/** Handles the login page, the register page and the Admin and Database Admin home pages. */
@Controller 
public class AuthController {

    private static final Logger log =
            LoggerFactory.getLogger(AuthController.class);

    private static final String USERNAME_PATTERN = "[A-Za-z0-9_.-]{3,50}";
    private static final int MAX_PASSWORD_BYTES = 72;

    private final AppUserRepository repository;
    private final SavedQueryRepository savedQueryRepository;
    private final PasswordEncoder passwordEncoder;
    private final ClaimResultRepository claimResultRepository;
    private final FeverEvaluationService feverEvaluationService;

    public AuthController(
            AppUserRepository repository,
            SavedQueryRepository savedQueryRepository,
            ClaimResultRepository claimResultRepository,
            PasswordEncoder passwordEncoder,
            FeverEvaluationService feverEvaluationService) {

        this.repository = repository;
        this.savedQueryRepository = savedQueryRepository;
        this.claimResultRepository = claimResultRepository;
        this.passwordEncoder = passwordEncoder;
        this.feverEvaluationService = feverEvaluationService;
    }

    /** Opens the login form; Spring Security processes the submitted credentials. */
    @GetMapping("/login")
    public String showLogin() {
        return "Html/login";
    }

    /** Opens public signup for regular users; privileged demo accounts come from schema.sql. */
    @GetMapping("/register")
    public String showRegister() {
        return "Html/register";
    }

    /** Opens the database administrator's navigation page. */
    @GetMapping("/dbadmin")
    public String showDatabaseAdmin() {
        return "Html/dbadmin_mainview";
    }

    /** Loads live database totals and the local FEVER diagnostic for the admin dashboard. */
    @GetMapping("/admin")
    public String showAdmin(Model model) {

        // Real database statistics
        model.addAttribute("totalUsers", repository.count());

        model.addAttribute("totalQueries",
                savedQueryRepository.count());

        // Five most recent questions
        model.addAttribute(
                "recentQuestions",
                savedQueryRepository.findAll(
                        PageRequest.of(
                                0,
                                5,
                                Sort.by(
                                        Sort.Direction.DESC,
                                        "createdAt")
                        )
                ).getContent()
        );

        // Real verification counts
        long supported =
                claimResultRepository.countByVerdict("Supported");

        long contradicted =
                claimResultRepository.countByVerdict("Contradicted");

        long totalVerified = supported + contradicted;

        double hallucinationRate = totalVerified > 0
                ? (contradicted * 100.0) / totalVerified
                : 0.0;

        model.addAttribute("supportedClaims", supported);

        model.addAttribute("contradictedClaims", contradicted);

        model.addAttribute("hallucinationRate", hallucinationRate);

        model.addAttribute("hasVerificationData",
                totalVerified > 0);

        // Run FEVER evaluation and display results on the dashboard.
        try {

            FeverEvaluationService.Report report =
                    feverEvaluationService.evaluate();

            model.addAttribute("dashboardFeverReport", report);

        } catch (IOException ex) {

            // Keep the dashboard available if FEVER data cannot be loaded.
            log.warn("Unable to load FEVER evaluation results", ex);

            model.addAttribute(
                    "dashboardFeverError",
                    "FEVER evaluation results are currently unavailable.");
        }

        return "Html/admin_mainview";
    }

    /** Validates signup, hashes the password with BCrypt and always stores the USER role. */
    @PostMapping("/register")
    public String register(@RequestParam String username,
                           @RequestParam String password,
                           @RequestParam String confirmPassword,
                           Model model) {

        username = username.trim();

        if (username.isBlank()) {
            return registerError(model, "Please enter a username");
        }
        if (!username.matches(USERNAME_PATTERN)) {
            return registerError(model,
                    "Username must be 3-50 characters: letters, numbers, '_', '.' or '-'.");
        }
        if (password.length() < 8) {
            return registerError(model, "Password must contain at least 8 characters.");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            return registerError(model, "Password is too long. Please use a shorter password.");
        }
        if (!password.equals(confirmPassword)) {
            return registerError(model, "Passwords do not match.");
        }
        if (repository.findByUsername(username).isPresent()) {
            return registerError(model, "That username is already taken.");
        }

        String passwordHash = passwordEncoder.encode(password);
        try {
            // Public signup always creates a regular user, regardless of submitted role fields.
            repository.save(new AppUser(username, passwordHash, "USER"));
        } catch (DataIntegrityViolationException ex) {
            // Handle a username taken after the availability check; let other failures use the shared handler.
            if (!(ex.getMostSpecificCause() instanceof SQLException sql)
                    || !"23505".equals(sql.getSQLState())) {
                throw ex;
            }
            return registerError(model, "That username is already taken.");
        }

        return "redirect:/login";
    }

    // Returns a readable validation message without putting passwords back into the form.
    private String registerError(Model model, String message) {
        model.addAttribute("error", message);
        return "Html/register";
    }
}

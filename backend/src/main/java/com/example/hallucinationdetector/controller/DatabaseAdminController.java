package com.example.hallucinationdetector.controller;

import com.example.hallucinationdetector.model.AppUser;
import com.example.hallucinationdetector.model.ClaimResult;
import com.example.hallucinationdetector.model.SavedQuery;
import com.example.hallucinationdetector.service.DatabaseRecordService;
import com.example.hallucinationdetector.repository.AppUserRepository;
import com.example.hallucinationdetector.repository.ClaimResultRepository;
import com.example.hallucinationdetector.repository.SavedQueryRepository;

import java.security.Principal;
import java.util.List;

import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
/** Pages for the Database Admin to view, edit and delete users, questions and claim results. */

@Controller
public class DatabaseAdminController {

    private final SavedQueryRepository savedQueryRepository;
    private final AppUserRepository appUserRepository;
    private final ClaimResultRepository claimResultRepository;
    private final DatabaseRecordService databaseRecords;

    public DatabaseAdminController(
            SavedQueryRepository savedQueryRepository,
            AppUserRepository appUserRepository,
            ClaimResultRepository claimResultRepository,
            DatabaseRecordService databaseRecords) {

        this.savedQueryRepository = savedQueryRepository;
        this.appUserRepository = appUserRepository;
        this.claimResultRepository = claimResultRepository;
        this.databaseRecords = databaseRecords;
    }

    /** Lists the selected supported table; an unknown table name falls back to saved queries. */
    @GetMapping("/dbadmin/database")
    public String viewDatabase(
            @RequestParam(defaultValue = "saved_query") String table,
            Model model) {

        if (!table.equals("saved_query")
                && !table.equals("app_user")
                && !table.equals("claim_result")) {

            table = "saved_query";

            model.addAttribute("notice",
                    "Unsupported table selected; showing saved_query.");
        }

        model.addAttribute("selectedTable", table);
        model.addAttribute("savedQueryCount", savedQueryRepository.count());
        model.addAttribute("appUserCount", appUserRepository.count());
        model.addAttribute("claimResultCount", claimResultRepository.count());

        if (table.equals("app_user")) {
            model.addAttribute("users", getAllUserRecords());

        } else if (table.equals("claim_result")) {
            model.addAttribute("claims", getAllClaimRecords());

        } else {
            model.addAttribute("queries", getAllDatabaseRecords());
        }

        return "Html/dbadmin_databaseview";
    }

    /** Returns saved questions newest first for the database pages. */
    public List<SavedQuery> getAllDatabaseRecords() {

        return savedQueryRepository.findAll(
                Sort.by(Sort.Direction.DESC, "createdAt"));
    }

    /** Returns accounts in ID order for the administrator's record selector. */
    public List<AppUser> getAllUserRecords() {

        return appUserRepository.findAll(
                Sort.by(Sort.Direction.ASC, "id"));
    }

    /** Returns the newest claim records first. */
    public List<ClaimResult> getAllClaimRecords() {

        return claimResultRepository.findAll(
                Sort.by(Sort.Direction.DESC, "id"));
    }

    /** Loads the records used by the edit and delete forms for all three tables. */
    @GetMapping("/dbadmin/update")
    public String updateDatabase(
            @RequestParam(defaultValue = "saved_query") String table,
            Model model) {

        model.addAttribute("queries", getAllDatabaseRecords());
        model.addAttribute("users", getAllUserRecords());
        model.addAttribute("claims", getAllClaimRecords());
        model.addAttribute("selectedTable", table);

        return "Html/dbadmin_updateview";
    }

    /** Delegates question edits to the service that clears stale verification results. */
    @PostMapping("/dbadmin/update/saved_query/{id}")
    public String updateSavedQuery(
            @PathVariable Long id,
            @RequestParam String question,
            @RequestParam(required = false) String answer,
            RedirectAttributes redirectAttributes) {

        try {

            boolean changed = databaseRecords.updateSavedQuery(
                    id, question, answer);

            return redirectWithSuccess(
                    redirectAttributes, changed
                    ? "Saved query updated. Previous claim results and scores were cleared; submit the question again to verify it."
                    : "No changes made. Existing verification results were preserved.");

        } catch (IllegalArgumentException ex) {

            return redirectWithError(
                    redirectAttributes, ex.getMessage());

        } catch (DataAccessException | TransactionException ex) {

            return redirectWithError(
                    redirectAttributes,
                    "Unable to update saved query. No changes committed.");
        }
    }

    /** Saves an edited claim and reports validation or database failures back to the form. */
    @PostMapping("/dbadmin/update/claim_result/{id}")
    public String updateClaimResult(
            @PathVariable Long id,
            @RequestParam String claimText,
            @RequestParam String verdict,
            @RequestParam(required = false) String evidenceSource,
            @RequestParam(required = false) String explanation,
            RedirectAttributes redirectAttributes) {

        try {

            databaseRecords.updateClaimResult(
                    id, claimText, verdict, evidenceSource, explanation);

            redirectAttributes.addFlashAttribute(
                    "success",
                    "Claim result saved. Changed verdicts are reflected in the saved scores.");

        } catch (IllegalArgumentException ex) {

            redirectAttributes.addFlashAttribute(
                    "error", ex.getMessage());

        } catch (DataAccessException | TransactionException ex) {

            redirectAttributes.addFlashAttribute(
                    "error",
                    "Unable to update claim result. No changes committed.");
        }

        return "redirect:/dbadmin/update?table=claim_result";
    }

    /** Removes a claim through the service so the parent question's scores are also updated. */
    @PostMapping("/dbadmin/delete/claim_result/{id}")
    public String deleteClaimResult(
            @PathVariable Long id,
            RedirectAttributes redirectAttributes) {

        try {

            databaseRecords.deleteClaimResult(id);

            redirectAttributes.addFlashAttribute(
                    "success",
                    "Claim result deleted. Saved scores recalculated.");

        } catch (IllegalArgumentException ex) {

            redirectAttributes.addFlashAttribute(
                    "error", ex.getMessage());

        } catch (DataAccessException | TransactionException ex) {

            redirectAttributes.addFlashAttribute(
                    "error",
                    "Unable to delete claim result. No changes committed.");
        }

        return "redirect:/dbadmin/update?table=claim_result";
    }

    /** Deletes child claims before their question; the transaction rolls back if either step fails. */
    @Transactional
    @PostMapping("/dbadmin/delete/saved_query/{id}")
    public String deleteSavedQuery(
            @PathVariable Long id,
            RedirectAttributes redirectAttributes) {

        if (!savedQueryRepository.existsById(id)) {

            return redirectWithError(
                    redirectAttributes, "Saved query not found.");
        }

        claimResultRepository.deleteForQuestion(id);
        savedQueryRepository.deleteById(id);

        return redirectWithSuccess(
                redirectAttributes, "Saved query deleted successfully.");
    }

    /** Checks role, username and account-protection rules before saving an account edit. */
    @PostMapping("/dbadmin/update/app_user/{id}")
    public String updateUser(
            @PathVariable Long id,
            @RequestParam String username,
            @RequestParam String role,
            Principal principal,
            RedirectAttributes redirectAttributes) {

        AppUser user = appUserRepository.findById(id).orElse(null);

        if (user == null) {

            return redirectWithError(
                    redirectAttributes, "User not found.");
        }

        if (username == null || username.isBlank()) {

            return redirectWithError(
                    redirectAttributes, "Username cannot be empty.");
        }

        username = username.trim();

        if (!isValidRole(role)) {

            return redirectWithError(
                    redirectAttributes, "Invalid account role.");
        }

        if (principal == null) {

            return redirectWithError(
                    redirectAttributes, "Authentication required.");
        }

        if (user.getUsername().equals(principal.getName())) {

            if (!username.equals(user.getUsername())
                    || !role.equals(user.getRole())) {

                return redirectWithError(
                        redirectAttributes,
                        "You cannot change your own username or role.");
            }
        }

        if (user.getRole().equals("DB_ADMIN")
                && !role.equals("DB_ADMIN")
                && appUserRepository.countByRole("DB_ADMIN") <= 1) {

            return redirectWithError(
                    redirectAttributes,
                    "Cannot remove the last database administrator.");
        }

        boolean usernameTaken = appUserRepository
                .findByUsername(username)
                .filter(existing -> !existing.getId().equals(id))
                .isPresent();

        if (usernameTaken) {

            return redirectWithError(
                    redirectAttributes, "Username already exists.");
        }

        user.setUsername(username);
        user.setRole(role);

        try {

            appUserRepository.saveAndFlush(user);

        } catch (DataIntegrityViolationException exception) {

            return redirectWithError(
                    redirectAttributes,
                    "Unable to update user. Username may already exist.");
        }

        return redirectWithSuccess(
                redirectAttributes, "User updated successfully.");
    }

    /** Checks self-deletion and the last DB_ADMIN; linked records produce a controlled database error. */
    @PostMapping("/dbadmin/delete/app_user/{id}")
    public String deleteUser(
            @PathVariable Long id,
            Principal principal,
            RedirectAttributes redirectAttributes) {

        AppUser user = appUserRepository.findById(id).orElse(null);

        if (user == null) {

            return redirectWithError(
                    redirectAttributes, "User not found.");
        }

        if (principal == null) {

            return redirectWithError(
                    redirectAttributes, "Authentication required.");
        }

        if (user.getUsername().equals(principal.getName())) {

            return redirectWithError(
                    redirectAttributes,
                    "You cannot delete your own account.");
        }

        if (user.getRole().equals("DB_ADMIN")
                && appUserRepository.countByRole("DB_ADMIN") <= 1) {

            return redirectWithError(
                    redirectAttributes,
                    "Cannot delete the last database administrator.");
        }

        try {

            appUserRepository.delete(user);
            appUserRepository.flush();

        } catch (DataIntegrityViolationException exception) {

            return redirectWithError(
                    redirectAttributes,
                    "Unable to delete user because related records exist.");
        }

        return redirectWithSuccess(
                redirectAttributes, "User deleted successfully.");
    }

    // Only these stored role names are recognized by the application's security rules.
    private boolean isValidRole(String role) {

        return "USER".equals(role)
                || "ADMIN".equals(role)
                || "DB_ADMIN".equals(role);
    }

    // Keeps an error message for the next request after redirecting to the edit page.
    private String redirectWithError(
            RedirectAttributes redirectAttributes,
            String message) {

        redirectAttributes.addFlashAttribute("error", message);

        return "redirect:/dbadmin/update";
    }

    // Keeps a successful operation's message across the redirect.
    private String redirectWithSuccess(
            RedirectAttributes redirectAttributes,
            String message) {

        redirectAttributes.addFlashAttribute("success", message);

        return "redirect:/dbadmin/update";
    }
}

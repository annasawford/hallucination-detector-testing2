package com.example.hallucinationdetector.controller;

import com.example.hallucinationdetector.repository.SavedQueryRepository;
import com.example.hallucinationdetector.repository.AppUserRepository;
import com.example.hallucinationdetector.model.AppUser;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import com.example.hallucinationdetector.repository.ClaimResultRepository;
import org.springframework.transaction.annotation.Transactional;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.Locale;
import com.example.hallucinationdetector.model.SavedQuery;
import com.example.hallucinationdetector.model.ClaimResult;
import com.example.hallucinationdetector.verification.VerificationSummary;
/** Shows a user's own past questions and lets them delete them. Users only see their own records. */
@Controller
public class HistoryController {
    //database access for saved questions, user accounts, and claim results
    private final SavedQueryRepository repository;
    private final AppUserRepository userRepository;
    private final ClaimResultRepository claimResultRepository;

    public HistoryController(SavedQueryRepository repository,
            AppUserRepository userRepository,
            ClaimResultRepository claimResultRepository) {
        //stores each repository in its field so methods below can use them
        this.repository = repository;
        this.userRepository = userRepository;
        this.claimResultRepository = claimResultRepository;
    }
    //runs when browser opens /history
    @GetMapping("/history")
    public String viewHistory(Model model, Authentication authentication,
            @RequestParam(value = "q", defaultValue = "") String query,
            @RequestParam(value = "filter", defaultValue = "all") String filter) {
        AppUser user = currentUser(authentication);

        query = query.trim();
        filter = switch (filter.toLowerCase(Locale.ROOT)) {
            case "contradicted" -> "contradicted";
            case "unresolved" -> "unresolved";
            default -> "all";
        };
        // Apply the search in the database while keeping every lookup scoped to this user.
        List<SavedQuery> history = query.isEmpty()
                ? repository.findByOwner_IdOrderByCreatedAtDesc(user.getId())
                : repository.findByOwner_IdAndQuestionContainingIgnoreCaseOrderByCreatedAtDesc(
                        user.getId(), query);
        List<SavedQuery> visibleHistory = new ArrayList<>();
        Map<Long, List<ClaimResult>> claimsByQuestion = new LinkedHashMap<>();
        Map<Long, VerificationSummary> summaries = new LinkedHashMap<>();
        for (SavedQuery record : history) {
            List<ClaimResult> claims = claimResultRepository.findBySavedQuery_IdOrderByIdAsc(record.getId());
            // Reconstruct legacy scores from persisted claim verdicts when available.
            int supported = 0, contradicted = 0, unresolved = 0;
            for (ClaimResult claim : claims) {
                if ("Supported".equalsIgnoreCase(claim.getVerdict())) supported++;
                else if ("Contradicted".equalsIgnoreCase(claim.getVerdict())) contradicted++;
                else unresolved++;
            }
            // Use the persisted summary when claim details are unavailable.
            if (claims.isEmpty() && record.getSupportedClaims() != null) {
                supported = record.getSupportedClaims();
                contradicted = record.getContradictedClaims() == null ? 0 : record.getContradictedClaims();
                unresolved = record.getUnresolvedClaims() == null ? 0 : record.getUnresolvedClaims();
            }
            VerificationSummary summary = VerificationSummary.fromCounts(
                    supported, contradicted, unresolved);
            // Use the same reconstructed verdict counts for filtering and for the displayed scores.
            boolean matches = switch (filter) {
                case "contradicted" -> summary.getContradicted() > 0;
                case "unresolved" -> summary.getUnresolved() > 0;
                default -> true;
            };
            if (matches) {
                visibleHistory.add(record);
                claimsByQuestion.put(record.getId(), claims);
                summaries.put(record.getId(), summary);
            }
        }
        model.addAttribute("history", visibleHistory);
        model.addAttribute("claimsByQuestion", claimsByQuestion);
        model.addAttribute("summaries", summaries);
        model.addAttribute("searchTerm", query);
        model.addAttribute("historyFilter", filter);
        model.addAttribute("historyFiltered", !query.isEmpty() || !filter.equals("all"));

        return "Html/userhistory";
    }

    @Transactional     //runs while method as one transaction
    @PostMapping("/history/delete/{id}")    //runs when a delete form is posted
    public String deleteQuestion(
            @PathVariable Long id,
            RedirectAttributes redirectAttributes,
            Authentication authentication) {
        AppUser user = currentUser(authentication);
        var record = repository.findByIdAndOwner_Id(id, user.getId());

        if (record.isPresent()) {        //question exists and belongs to this user
            claimResultRepository.deleteForQuestion(id);    //deletes questions claims results first
            repository.delete(record.get());

            redirectAttributes.addFlashAttribute(
                    "message",
                    "Question deleted successfully.");

        } else {

            redirectAttributes.addFlashAttribute(    //tells next page the delete worked
                    "message",
                    "Question not found.");
        }

        return "redirect:/history";
    }
    //works out user account signed in
    private AppUser currentUser(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new org.springframework.security.access.AccessDeniedException("Login required");
        }
        return userRepository.findByUsername(authentication.getName())
                .orElseThrow(() -> new org.springframework.security.access.AccessDeniedException("User not found"));
    }
}

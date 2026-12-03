//runs admin api models page, admin can see api model and status, enter or change API key, and switch btwn live and offline mode
package com.example.hallucinationdetector.controller;

import com.example.hallucinationdetector.llm.LLMClient;
import com.example.hallucinationdetector.llm.ApiKeyService;
import com.example.hallucinationdetector.service.TestModeService;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
/** Admin page for the Gemini status, the temporary API key and the offline-mode switch. */

@Controller
public class ApiModelsController {

    private final LLMClient llmClient;
    private final ApiKeyService apiKeyService;
    private final TestModeService testModeService;

    public ApiModelsController(
            LLMClient llmClient,
            ApiKeyService apiKeyService,
            TestModeService testModeService) {

        this.llmClient = llmClient;
        this.apiKeyService = apiKeyService;
        this.testModeService = testModeService;
    }

    /** Shows configuration and mode status without making a Gemini request. */
    @GetMapping("/admin/api-models")
    public String showApiModels(Model model) {

        model.addAttribute("provider", "Google Gemini");

        model.addAttribute("activeModel",
                llmClient.getActiveModel());

        model.addAttribute("keyConfigured",
                llmClient.isApiKeyConfigured());

        model.addAttribute("connectionStatus", "Not tested");

        model.addAttribute("temporaryKeyConfigured",
                apiKeyService.hasTemporaryKey());

        model.addAttribute("testMode",
                testModeService.isEnabled());

        model.addAttribute("exampleQuestions",
                testModeService.getExampleQuestions());

        return "Html/api_models";
    }

    /** Stores a nonblank key as a temporary override for the current application run. */
    @PostMapping("/admin/api-models/key")
    public String saveApiKey(
            @RequestParam("apiKey") String apiKey,
            RedirectAttributes flash) {

        if (apiKey == null || apiKey.isBlank()) {

            flash.addFlashAttribute("keyError",
                    "Please enter an API key.");

        } else {

            apiKeyService.setKey(apiKey);

            flash.addFlashAttribute("keySuccess",
                    "Temporary API key saved. "
                    + "It will reset when the application restarts.");
        }

        return "redirect:/admin/api-models";
    }

    /** Clears the temporary key so the configured key can be used again. */
    @PostMapping("/admin/api-models/key/clear")
    public String clearApiKey(RedirectAttributes flash) {

        apiKeyService.clearKey();

        flash.addFlashAttribute("keySuccess",
                "Temporary API key cleared.");

        return "redirect:/admin/api-models";
    }

    // Allows administrators to switch between live and offline mode.
    @PostMapping("/admin/api-models/test-mode")
    public String updateTestMode(
            @RequestParam("enabled") boolean enabled,
            RedirectAttributes flash) {

        testModeService.setEnabled(enabled);
//show message that matches mode chosen
        if (enabled) {

            flash.addFlashAttribute("modeSuccess",
                    "Offline test mode enabled. "
                    + "Predefined answers and local evidence will be used.");

        } else {

            flash.addFlashAttribute("modeSuccess",
                    "Offline test mode disabled. "
                    + "Live Gemini verification is enabled.");
        }

        return "redirect:/admin/api-models";
    }
}

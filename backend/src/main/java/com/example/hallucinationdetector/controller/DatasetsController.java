package com.example.hallucinationdetector.controller;

import java.io.IOException;
import jakarta.servlet.http.HttpSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import com.example.hallucinationdetector.evaluation.FeverDatasetLoader;
import com.example.hallucinationdetector.evaluation.FeverEvaluationService;
import com.example.hallucinationdetector.evaluation.FeverEvaluationService.Report;

/** Admin-only dataset diagnostic. SecurityConfig protects both routes and enables CSRF. */
@Controller
public class DatasetsController {
    private static final Logger LOG = LoggerFactory.getLogger(DatasetsController.class);
    private static final String REPORT_KEY = DatasetsController.class.getName() + ".report";
    private final FeverDatasetLoader loader;
    private final FeverEvaluationService evaluation;

    public DatasetsController(FeverDatasetLoader loader, FeverEvaluationService evaluation) {
        this.loader = loader;
        this.evaluation = evaluation;
    }

    /** Shows dataset availability and the session's latest report if its dataset is still current. */
    @GetMapping("/admin/datasets")
    public String showDatasets(Model model, HttpSession session) {
        try {
            var dataset = loader.load();
            model.addAttribute("feverStatus", "Available · " + dataset.cases().size() + " entries");
            model.addAttribute("feverLabels", dataset.labelCount("SUPPORTS") + " Supports · "
                    + dataset.labelCount("REFUTES") + " Refutes · "
                    + dataset.labelCount("NOT ENOUGH INFO") + " Not Enough Info");
            model.addAttribute("evaluationReady", true);
            model.addAttribute("readyCount", dataset.readyCount());
            model.addAttribute("reviewCount", dataset.cases().size() - dataset.readyCount());
            Object previous = session.getAttribute(REPORT_KEY);
            if (previous instanceof Report report && report.fingerprint().equals(dataset.fingerprint())) {
                model.addAttribute("evaluationReport", report);
            } else {
                session.removeAttribute(REPORT_KEY);
            }
        } catch (IOException e) {
            session.removeAttribute(REPORT_KEY);
            model.addAttribute("feverStatus", "Dataset unavailable");
            model.addAttribute("evaluationReady", false);
            model.addAttribute("datasetError", "The evaluation files are missing or failed validation. "
                    + "Restore the complete database/FEVER folder and try again.");
            LOG.warn("Could not load the FEVER evaluation pack: {}", e.getMessage());
        }
        return "Html/datasets";
    }

    /** Redirect after running so refreshing the results does not submit another run. */
    @PostMapping("/admin/datasets/evaluate")
    public String runEvaluation(HttpSession session, RedirectAttributes redirect) {
        session.removeAttribute(REPORT_KEY);
        try {
            session.setAttribute(REPORT_KEY, evaluation.evaluate());
        } catch (IOException e) {
            redirect.addFlashAttribute("evaluationError",
                    "Evaluation could not run. Check the dataset files and try again.");
            LOG.warn("FEVER evaluation failed: {}", e.getMessage());
        }
        return "redirect:/admin/datasets#evaluation";
    }
}

package com.example.hallucinationdetector.evaluation;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;
import com.example.hallucinationdetector.controller.DatasetsController;
import com.example.hallucinationdetector.evaluation.FeverDatasetLoader.Dataset;
import com.example.hallucinationdetector.evaluation.FeverEvaluationService.Report;
import com.example.hallucinationdetector.verification.WikipediaClient;

/** Checks graceful failure and prevents stale results from surviving a failed run or changed pack. */
class DatasetsControllerTest {
    private final FeverDatasetLoader loader = mock(FeverDatasetLoader.class);
    private final FeverEvaluationService evaluator = mock(FeverEvaluationService.class);
    private final WikipediaClient wikipedia = new WikipediaClient();
    private final DatasetsController controller = new DatasetsController(loader, evaluator, wikipedia);
    private final MockHttpSession session = new MockHttpSession();

    @Test
    void missingDatasetDisablesRunAndHidesOldResults() throws IOException {
        storeReport();
        when(loader.load()).thenThrow(new IOException("Missing file with internal path"));
        var model = new ExtendedModelMap();
        assertEquals("Html/datasets", controller.showDatasets(model, session));
        assertEquals(false, model.get("evaluationReady"));
        assertEquals(5, model.get("wikiArticleLimit"));
        assertEquals(1200, model.get("wikiExcerptLength"));
        assertFalse(model.containsAttribute("evaluationReport"));
        assertFalse(model.get("datasetError").toString().contains("internal path"));
        assertFalse(session.getAttributeNames().hasMoreElements());
    }

    @Test
    void failedRunClearsPreviousResultAndReturnsFriendlyMessage() throws IOException {
        storeReport();
        when(evaluator.evaluate()).thenThrow(new IOException("Bad checksum"));
        var redirect = new RedirectAttributesModelMap();
        assertEquals("redirect:/admin/datasets#evaluation", controller.runEvaluation(session, redirect));
        assertTrue(redirect.getFlashAttributes().containsKey("evaluationError"));
        assertFalse(session.getAttributeNames().hasMoreElements());
    }

    @Test
    void changedPackInvalidatesPreviouslyCompletedResults() throws IOException {
        storeReport();
        when(loader.load()).thenReturn(new Dataset(List.of(), "changed"));
        var model = new ExtendedModelMap();
        controller.showDatasets(model, session);
        assertFalse(model.containsAttribute("evaluationReport"));
        assertFalse(session.getAttributeNames().hasMoreElements());
    }

    private void storeReport() throws IOException {
        when(evaluator.evaluate()).thenReturn(new Report("2026-12-02T00:00:00Z", "original", List.of()));
        controller.runEvaluation(session, new RedirectAttributesModelMap());
    }
}

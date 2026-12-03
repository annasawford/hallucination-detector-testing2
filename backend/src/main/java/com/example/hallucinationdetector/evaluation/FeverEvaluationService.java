package com.example.hallucinationdetector.evaluation;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import com.example.hallucinationdetector.factcheck.FactChecker;
import com.example.hallucinationdetector.evaluation.FeverDatasetLoader.Case;
import com.example.hallucinationdetector.evaluation.FeverDatasetLoader.Dataset;
import com.example.hallucinationdetector.evaluation.FeverDatasetLoader.Reference;

/** Runs a reproducible diagnostic of the existing Java checker, without any API calls. */
@Service
public class FeverEvaluationService {
    private final FeverDatasetLoader loader;
    private final FactChecker checker = new FactChecker();

    public FeverEvaluationService(FeverDatasetLoader loader) {
        this.loader = loader;
    }

    /** Loads the reviewed local pack and compares checker predictions with the expected labels. */
    public Report evaluate() throws IOException {
        return evaluate(loader.load());
    }

    // Package visibility allows tests to verify scoring independently of file loading.
    Report evaluate(Dataset dataset) {
        List<Result> results = new ArrayList<>();
        for (Case row : dataset.cases()) {
            if (!row.eligible()) {
                results.add(new Result(row, "Not evaluated", false, ""));
                continue;
            }
            // Gold labels and review notes are deliberately excluded from verification inputs.
            var prediction = checker.verifyClaim(row.claim(),
                    row.references().stream().map(Reference::text).toList());
            String predicted = switch (prediction.label()) {
                case FactChecker.SUPPORTED -> "SUPPORTS";
                case FactChecker.CONTRADICTED -> "REFUTES";
                default -> "NOT ENOUGH INFO";
            };
            results.add(new Result(row, predicted, predicted.equals(row.expected()), prediction.bestSource));
        }
        return new Report(Instant.now().toString(), dataset.fingerprint(), List.copyOf(results));
    }

    public record Result(Case sample, String predicted, boolean correct, String usedEvidence) {
        public String outcome() {
            return !sample.eligible() ? "Needs review" : correct ? "Correct" : "Incorrect";
        }
    }

    /** Every eligible row stays in the denominator, including unresolved predictions. */
    public record Report(String completedAt, String fingerprint, List<Result> results) {
        public long evaluated() { return results.stream().filter(r -> r.sample().eligible()).count(); }
        public long excluded() { return results.size() - evaluated(); }
        public long correct() { return results.stream().filter(Result::correct).count(); }
        public long unresolved() {
            return results.stream().filter(r -> r.sample().eligible()
                    && r.predicted().equals("NOT ENOUGH INFO")).count();
        }
        /** Correct / eligible cases * 100; unresolved predictions remain in the scored total. */
        public double accuracy() { return evaluated() == 0 ? 0 : 100.0 * correct() / evaluated(); }
    }
}

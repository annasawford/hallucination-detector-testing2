package com.example.hallucinationdetector.claim;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/** Removes Markdown formatting and treats each answer sentence as a claim. */
@Service
public class ClaimExtractor {
    // Skip short fragments that are unlikely to be useful claims.
    private static final int MIN_WORDS = 3;
    private static final Pattern CODE_FENCE = Pattern.compile("^(`{3,}|~{3,}).*$");
    private static final Pattern HEADING = Pattern.compile("^#{1,6}(?:\\s+.*)?$");
    /** Cleans each line before splitting sentences, keeping statements from lists. */
    public List<String> extractClaims(String answer) {
        List<String> claims = new ArrayList<>();
        if (answer == null || answer.isBlank()) {
            return claims;
        }

        String fence = null;
        for (String line : answer.split("\\R+")) {
            String trimmed = line.trim();
            // Skip fenced code and headings instead of treating them as evidence claims.
            if (fence != null) {
                if (trimmed.matches(Pattern.quote(fence.substring(0, 1))
                        + "{" + fence.length() + ",}\\s*")) fence = null;
                continue;
            }
            var openingFence = CODE_FENCE.matcher(trimmed);
            if (openingFence.matches()) {
                fence = openingFence.group(1);
                continue;
            }
            if (HEADING.matcher(trimmed).matches()) continue;
            String cleaned = cleanLine(line);

            // An intro line such as "Here are the main points:" is not a claim.
            if (cleaned.isBlank() || cleaned.endsWith(":")) {
                continue;
            }

            for (String sentence : cleaned.split("(?<=[.!?])\\s+")) {
                String claim = sentence.trim();
                if (wordCount(claim) >= MIN_WORDS) {
                    claims.add(claim);
                }
            }
        }
        return claims;
    }

    // Removes list markers (-, *, 1.), markdown symbols (#, **, `) and extra spaces.
    private String cleanLine(String line) {
        String text = line.trim();
        text = text.replaceFirst("^(#+\\s*|[*\\-•]\\s+|\\d+[.)]\\s+)", "");
        text = text.replace("**", "").replace("__", "").replace("`", "");
        return text.trim();
    }

    private int wordCount(String text) {
        if (text.isBlank()) {
            return 0;
        }
        return text.trim().split("\\s+").length;
    }
}

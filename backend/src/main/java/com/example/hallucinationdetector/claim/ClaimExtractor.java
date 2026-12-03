package com.example.hallucinationdetector.claim;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
/** Extracts sentence-sized claims from prose while skipping headings and fenced code. */
@Service
public class ClaimExtractor {
    // Smallest sentence (in words) that is worth checking as a claim.
    private static final int MIN_WORDS = 3;
    private static final Pattern CODE_FENCE = Pattern.compile("^(`{3,}|~{3,}).*$");
    private static final Pattern HEADING = Pattern.compile("^#{1,6}(?:\\s+.*)?$");
    // Splits an AI answer into individual sentences, one claim per sentence.
    // Gemini often answers with bullet lists, numbered lists and **bold** text, so each line is cleaned first and then split into sentences.
    public List<String> extractClaims(String answer) {
        List<String> claims = new ArrayList<>();
        if (answer == null || answer.isBlank()) {
            return claims;
        }

        String fence = null;
        for (String line : answer.split("\\R+")) {
            String trimmed = line.trim();
            // Explicit Markdown code blocks and headings are formatting, not claims.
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
    // Counts words for the minimum-claim-length check in extractClaims.
    private int wordCount(String text) {
        if (text.isBlank()) {
            return 0;
        }
        return text.trim().split("\\s+").length;
    }
}


package com.example.hallucinationdetector.verification;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.springframework.stereotype.Service;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
/** Gets short pieces of Wikipedia text to use as evidence. Returns an empty list if the internet fails. */

@Service
public class WikipediaClient {

    /** Settings are shared by live searches and return to these defaults after a restart. */
    public record RetrievalSettings(int articleLimit, int excerptLength) { }

    private static final RetrievalSettings DEFAULT_SETTINGS = new RetrievalSettings(5, 1200);
    private volatile RetrievalSettings retrievalSettings = DEFAULT_SETTINGS;

    private static final Set<String> COMMON_WORDS = Set.of(
            "a", "an", "the", "of", "to", "in", "on", "for",
            "is", "are", "was", "were", "be", "and", "or");

    /** Holds an article's title, introduction text, source URL and Wikipedia search rank. */
    public static class Passage {
        private final String title;
        private final String text;
        private final String url;
        private final int rank;

        public Passage(String title, String text, String url, int rank) {
            this.title = title;
            this.text = text;
            this.url = url;
            this.rank = rank;
        }

        public String getTitle() {
            return title;
        }

        public String getText() {
            return text;
        }

        public String getUrl() {
            return url;
        }

        public int getRank() {
            return rank;
        }
    }

    private final HttpClient http;

    private final ObjectMapper mapper = new ObjectMapper();

    public WikipediaClient() {
        this(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
    }

    // Allows tests to inspect outgoing requests without contacting Wikipedia.
    WikipediaClient(HttpClient http) {
        this.http = http;
    }

    public RetrievalSettings getRetrievalSettings() {
        return retrievalSettings;
    }

    /** Validates both values before replacing the settings used by future searches. */
    public void updateRetrievalSettings(int articleLimit, int excerptLength) {
        if (articleLimit < 1 || articleLimit > 5) {
            throw new IllegalArgumentException("Articles per search must be between 1 and 5.");
        }
        if (excerptLength < 100 || excerptLength > 1200) {
            throw new IllegalArgumentException("Excerpt length must be between 100 and 1200 characters.");
        }
        retrievalSettings = new RetrievalSettings(articleLimit, excerptLength);
    }

    public void resetRetrievalSettings() {
        retrievalSettings = DEFAULT_SETTINGS;
    }

    /** Retrieves article introductions using the current limits, in Wikipedia search order. */
    public List<Passage> search(String query) {
        List<Passage> passages = new ArrayList<>();

        if (query == null || query.isBlank()) {
            return passages;
        }

        try {
            String searchQuery = simplifyQuery(query);
            // Read one snapshot so a concurrent settings change cannot mix request limits.
            RetrievalSettings settings = retrievalSettings;

            String url = "https://en.wikipedia.org/w/api.php"
                    + "?action=query"
                    + "&format=json"
                    + "&generator=search"
                    + "&gsrnamespace=0"
                    + "&gsrlimit=" + settings.articleLimit()
                    + "&gsrsearch=" + encode(searchQuery)
                    + "&prop=extracts"
                    + "&exintro=1"
                    + "&explaintext=1"
                    + "&exchars=" + settings.excerptLength()
                    + "&exlimit=" + settings.articleLimit();

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(15))
                    .header("User-Agent",
                            "HallucinationDetector/1.0 (academic project)")
                    .GET()
                    .build();

            HttpResponse<String> response = http.send(
                    request,
                    HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() != 200) {
                System.err.println(
                        "Wikipedia returned HTTP " + response.statusCode());
                return passages;
            }

            JsonNode root = mapper.readTree(response.body());
            JsonNode pages = root.path("query").path("pages");

            if (!pages.isObject()) {
                return passages;
            }

            var iterator = pages.properties().iterator();

            while (iterator.hasNext()) {
                JsonNode page = iterator.next().getValue();

                String title = page.path("title").asText("");
                String text = page.path("extract").asText("");
                int rank = page.path("index").asInt(999);

                if (title.isBlank() || text.isBlank()) {
                    continue;
                }

                passages.add(new Passage(
                        title,
                        text.trim(),
                        makeUrl(title),
                        rank));
            }

            passages.sort(
                    Comparator.comparingInt(Passage::getRank));

        } catch (Exception e) {
            System.err.println(
                    "Wikipedia retrieval failed: " + e.getMessage());
        }

        return passages;
    }

    // Uses familiar CS topic names when available; otherwise keeps the first eight non-common words.
    private String simplifyQuery(String query) {
        String q = query.trim();

        String lower = q.toLowerCase();

        if (lower.contains("tcp") ||
                lower.contains("transmission control protocol")) {
            return "Transmission Control Protocol";
        }

        if (lower.contains("udp") ||
                lower.contains("user datagram protocol")) {
            return "User Datagram Protocol";
        }

        if (lower.contains("python")) {
            return "Python programming language";
        }

        if (lower.contains("java")) {
            return "Java programming language";
        }

        if (lower.contains("linux")) {
            return "Linux operating system";
        }

        if (lower.contains("http")) {
            return "Hypertext Transfer Protocol";
        }

        String[] words = q.replaceAll("[^a-zA-Z0-9]+", " ").trim().split("\\s+");
        List<String> searchWords = new ArrayList<>();

        for (String word : words) {
            if (word.isEmpty() || COMMON_WORDS.contains(word.toLowerCase(Locale.ROOT))) {
                continue;
            }

            searchWords.add(word);
            if (searchWords.size() == 8) {
                break;
            }
        }

        return searchWords.isEmpty() ? q : String.join(" ", searchWords);
    }

    // Builds a source link from the article title, escaping spaces and special characters.
    private static String makeUrl(String title) {
        return "https://en.wikipedia.org/wiki/"
                + encode(title.replace(' ', '_'))
                        .replace("+", "%20");
    }

    // Encodes text safely for a Wikipedia query or article URL.
    private static String encode(String value) {
        return URLEncoder.encode(
                value,
                StandardCharsets.UTF_8);
    }
}

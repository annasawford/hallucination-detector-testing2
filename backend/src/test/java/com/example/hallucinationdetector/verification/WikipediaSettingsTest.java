package com.example.hallucinationdetector.verification;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Checks the real request parameters without needing an internet connection. */
class WikipediaSettingsTest {
    private final HttpClient http = mock(HttpClient.class);
    private final WikipediaClient wikipedia = new WikipediaClient(http);

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setup() throws Exception {
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(200);
        when(response.body()).thenReturn("""
                {"query":{"pages":{
                  "2":{"title":"Second","extract":"Second article.","index":2},
                  "1":{"title":"First","extract":"First article.","index":1}
                }}}
                """);
        when(http.send(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()))
                .thenReturn(response);
    }

    @Test
    void defaultsKeepOriginalRequestLimitsAndSearchOrder() throws Exception {
        var passages = wikipedia.search("What is Python?");
        assertRequestLimits(5, 1200);
        assertEquals(2, passages.size());
        assertEquals("First", passages.get(0).getTitle());
        assertEquals("Second", passages.get(1).getTitle());
    }

    @Test
    void savedSettingsChangeAllThreeOutgoingLimits() throws Exception {
        wikipedia.updateRetrievalSettings(2, 600);
        wikipedia.search("What is Python?");
        assertRequestLimits(2, 600);
    }

    @Test
    void resetRestoresDefaultRequestLimits() throws Exception {
        wikipedia.updateRetrievalSettings(1, 100);
        wikipedia.resetRetrievalSettings();
        wikipedia.search("What is Python?");
        assertRequestLimits(5, 1200);
    }

    @Test
    void invalidSettingsLeaveBothPreviousValuesUnchanged() {
        wikipedia.updateRetrievalSettings(3, 700);
        for (int[] values : new int[][] { {0, 600}, {6, 600}, {2, 99}, {2, 1201} }) {
            assertThrows(IllegalArgumentException.class,
                    () -> wikipedia.updateRetrievalSettings(values[0], values[1]));
            assertEquals(new WikipediaClient.RetrievalSettings(3, 700), wikipedia.getRetrievalSettings());
        }
    }

    @Test
    void minimumLimitsAreAcceptedInTheRequest() throws Exception {
        wikipedia.updateRetrievalSettings(1, 100);
        wikipedia.search("What is Python?");
        assertRequestLimits(1, 100);
    }

    @Test
    void retrievalFailureStillReturnsEmptyEvidence() throws Exception {
        when(http.send(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()))
                .thenThrow(new IOException("Connection unavailable"));
        assertTrue(wikipedia.search("What is Python?").isEmpty());
    }

    private void assertRequestLimits(int articles, int characters) throws Exception {
        var request = ArgumentCaptor.forClass(HttpRequest.class);
        verify(http).send(request.capture(), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any());
        String query = request.getValue().uri().getRawQuery();
        assertTrue(query.contains("&gsrlimit=" + articles + "&"));
        assertTrue(query.contains("&exchars=" + characters + "&"));
        assertTrue(query.endsWith("&exlimit=" + articles));
    }
}

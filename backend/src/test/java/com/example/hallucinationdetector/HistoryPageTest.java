package com.example.hallucinationdetector;

import com.example.hallucinationdetector.config.AccountAdvice;
import com.example.hallucinationdetector.config.DatabaseErrorHandler;
import com.example.hallucinationdetector.config.SecurityConfig;
import com.example.hallucinationdetector.controller.HistoryController;
import com.example.hallucinationdetector.model.AppUser;
import com.example.hallucinationdetector.model.ClaimResult;
import com.example.hallucinationdetector.model.SavedQuery;
import com.example.hallucinationdetector.repository.AppUserRepository;
import com.example.hallucinationdetector.repository.ClaimResultRepository;
import com.example.hallucinationdetector.repository.SavedQueryRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Exercises the real history template and security filters with controlled database failures. */
@SpringBootTest(classes = HistoryPageTest.PageConfiguration.class, properties = {
        "spring.autoconfigure.exclude=org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration,"
                + "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration" })
class HistoryPageTest {
    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    @Import({ HistoryController.class, DatabaseErrorHandler.class, AccountAdvice.class, SecurityConfig.class })
    static class PageConfiguration { }

    @Autowired WebApplicationContext context;
    @Autowired FilterChainProxy securityFilters;
    @MockitoBean AppUserRepository users;
    @MockitoBean SavedQueryRepository questions;
    @MockitoBean ClaimResultRepository claims;
    private MockMvc mvc;
    private MockHttpSession session;
    private AppUser user;

    @BeforeEach
    void setup() {
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(securityFilters).build();
        var principal = User.withUsername("history-test").password("unused").roles("USER").build();
        var security = SecurityContextHolder.createEmptyContext();
        security.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()));
        session = new MockHttpSession();
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, security);
        user = new AppUser("history-test", "unused", "USER");
        ReflectionTestUtils.setField(user, "id", 1L);
        when(users.findByUsername("history-test")).thenReturn(Optional.of(user));
    }

    @Test
    void genuinelyEmptyHistoryShowsTheNormalEmptyState() throws Exception {
        when(questions.findByOwner_IdOrderByCreatedAtDesc(1L)).thenReturn(List.of());
        String html = page();
        assertTrue(html.contains("No saved questions for this account yet"));
        assertFalse(html.contains("temporarily unavailable"));
    }

    @Test
    void savedHistoryStillRendersItsAnswerAndVerificationDetails() throws Exception {
        SavedQuery record = record(10L, "What is Java?");
        when(questions.findByOwner_IdOrderByCreatedAtDesc(1L)).thenReturn(List.of(record));
        when(claims.findBySavedQuery_IdOrderByIdAsc(10L)).thenReturn(List.of(
                new ClaimResult(record, "Java is a programming language.", "Supported", null, "Saved reference")));
        String html = page();
        assertTrue(html.contains("What is Java?") && html.contains("Saved answer"));
        assertTrue(html.contains("Java is a programming language.") && html.contains("100.0%"));
        assertFalse(html.contains("temporarily unavailable"));
        verify(questions).findByOwner_IdOrderByCreatedAtDesc(1L);
    }

    @Test
    void searchUsesTheSignedInOwnerAndKeepsTheTrimmedQuery() throws Exception {
        SavedQuery record = record(10L, "What is Java?");
        when(questions.findByOwner_IdAndQuestionContainingIgnoreCaseOrderByCreatedAtDesc(1L, "Java"))
                .thenReturn(List.of(record));
        when(claims.findBySavedQuery_IdOrderByIdAsc(10L)).thenReturn(List.of());

        String html = page(get("/history").param("q", "  Java  "));

        assertTrue(html.contains("What is Java?") && html.contains("value=\"Java\""));
        assertTrue(html.contains("Questions found: 1"));
        verify(questions).findByOwner_IdAndQuestionContainingIgnoreCaseOrderByCreatedAtDesc(1L, "Java");
        verify(questions, never()).findByOwner_IdOrderByCreatedAtDesc(anyLong());
        verify(questions, never()).findAll();
    }

    @Test
    void contradictedFilterUsesClaimRowsAndFallsBackToLegacyCounts() throws Exception {
        SavedQuery supported = record(10L, "Supported record");
        supported.setContradictedClaims(99); // Stored totals must not override actual claim rows.
        SavedQuery contradicted = record(11L, "Contradicted record");
        SavedQuery legacy = record(12L, "Legacy contradiction");
        legacy.setSupportedClaims(0);
        legacy.setContradictedClaims(1);
        when(questions.findByOwner_IdOrderByCreatedAtDesc(1L))
                .thenReturn(List.of(supported, contradicted, legacy));
        when(claims.findBySavedQuery_IdOrderByIdAsc(10L)).thenReturn(List.of(
                new ClaimResult(supported, "Supported fact", "Supported", null, null)));
        when(claims.findBySavedQuery_IdOrderByIdAsc(11L)).thenReturn(List.of(
                new ClaimResult(contradicted, "Incorrect fact", "Contradicted", null, null)));
        when(claims.findBySavedQuery_IdOrderByIdAsc(12L)).thenReturn(List.of());

        String html = page(get("/history").param("filter", "contradicted"));

        assertFalse(html.contains("Supported record"));
        assertTrue(html.contains("Contradicted record") && html.contains("Legacy contradiction"));
        assertTrue(html.contains("Questions found: 2"));
    }

    @Test
    void unresolvedFilterIncludesInsufficientAndUncheckedClaims() throws Exception {
        SavedQuery supported = record(10L, "Resolved record");
        SavedQuery insufficient = record(11L, "Missing evidence record");
        SavedQuery unchecked = record(12L, "Unchecked record");
        when(questions.findByOwner_IdOrderByCreatedAtDesc(1L))
                .thenReturn(List.of(supported, insufficient, unchecked));
        when(claims.findBySavedQuery_IdOrderByIdAsc(10L)).thenReturn(List.of(
                new ClaimResult(supported, "Supported fact", "Supported", null, null)));
        when(claims.findBySavedQuery_IdOrderByIdAsc(11L)).thenReturn(List.of(
                new ClaimResult(insufficient, "Unresolved fact", "Insufficient evidence", null, null)));
        when(claims.findBySavedQuery_IdOrderByIdAsc(12L)).thenReturn(List.of(
                new ClaimResult(unchecked, "Unchecked fact", "Unchecked", null, null)));

        String html = page(get("/history").param("filter", "unresolved"));

        assertFalse(html.contains("Resolved record"));
        assertTrue(html.contains("Missing evidence record") && html.contains("Unchecked record"));
        assertTrue(html.contains("Questions found: 2"));
    }

    @Test
    void searchAndVerdictFilterWorkTogether() throws Exception {
        SavedQuery correct = record(10L, "IPv4 correct record");
        SavedQuery incorrect = record(11L, "IPv4 incorrect record");
        when(questions.findByOwner_IdAndQuestionContainingIgnoreCaseOrderByCreatedAtDesc(1L, "IPv4"))
                .thenReturn(List.of(correct, incorrect));
        when(claims.findBySavedQuery_IdOrderByIdAsc(10L)).thenReturn(List.of(
                new ClaimResult(correct, "IPv4 has 32 bits", "Supported", null, null)));
        when(claims.findBySavedQuery_IdOrderByIdAsc(11L)).thenReturn(List.of(
                new ClaimResult(incorrect, "IPv4 has 64 bits", "Contradicted", null, null)));

        String html = page(get("/history").param("q", "IPv4").param("filter", "contradicted"));

        assertTrue(html.contains("IPv4 incorrect record"));
        assertFalse(html.contains("IPv4 correct record"));
        assertTrue(html.contains("value=\"IPv4\""));
        assertTrue(html.contains("value=\"contradicted\" selected=\"selected\""));
    }

    @Test
    void noSearchMatchesDoesNotClaimTheAccountHasNoHistory() throws Exception {
        when(questions.findByOwner_IdAndQuestionContainingIgnoreCaseOrderByCreatedAtDesc(1L, "missing"))
                .thenReturn(List.of());

        String html = page(get("/history").param("q", "missing"));

        assertTrue(html.contains("No questions match your search and filter"));
        assertFalse(html.contains("No saved questions for this account yet"));
        assertTrue(html.contains("href=\"/history\">Clear</a>"));
    }

    @Test
    void searchTextIsEscapedInTheRenderedForm() throws Exception {
        String query = "<script>alert(1)</script>";
        when(questions.findByOwner_IdAndQuestionContainingIgnoreCaseOrderByCreatedAtDesc(1L, query))
                .thenReturn(List.of());

        String html = page(get("/history").param("q", query));

        assertFalse(html.contains(query));
        assertTrue(html.contains("&lt;script&gt;"));
    }

    @Test
    void blankSearchAndUnknownFilterReturnTheNormalHistoryView() throws Exception {
        when(questions.findByOwner_IdOrderByCreatedAtDesc(1L))
                .thenReturn(List.of(record(10L, "Visible record")));
        when(claims.findBySavedQuery_IdOrderByIdAsc(10L)).thenReturn(List.of());

        String html = page(get("/history").param("q", "  ").param("filter", "unknown"));

        assertTrue(html.contains("Visible record"));
        assertFalse(html.contains("Questions found:"));
        assertTrue(html.contains("value=\"all\" selected=\"selected\""));
        verify(questions).findByOwner_IdOrderByCreatedAtDesc(1L);
    }

    @Test
    void accountLookupFailureShowsTheRetryMessage() throws Exception {
        when(users.findByUsername("history-test")).thenThrow(databaseFailure());
        assertUnavailable();
        verifyNoInteractions(questions, claims);
    }

    @Test
    void historyQueryFailureShowsTheRetryMessage() throws Exception {
        when(questions.findByOwner_IdOrderByCreatedAtDesc(1L)).thenThrow(databaseFailure());
        assertUnavailable();
    }

    @Test
    void claimReadFailureDiscardsPartialHistoryAndSummaries() throws Exception {
        when(questions.findByOwner_IdOrderByCreatedAtDesc(1L)).thenReturn(List.of(
                record(10L, "First question"), record(11L, "Second question")));
        when(claims.findBySavedQuery_IdOrderByIdAsc(10L)).thenReturn(List.of());
        when(claims.findBySavedQuery_IdOrderByIdAsc(11L)).thenThrow(databaseFailure());
        String html = assertUnavailable();
        assertFalse(html.contains("First question") || html.contains("Second question"));
    }

    @Test
    void retryDisplaysHistoryAfterDatabaseRecovery() throws Exception {
        when(questions.findByOwner_IdOrderByCreatedAtDesc(1L))
                .thenThrow(databaseFailure()).thenReturn(List.of(record(10L, "Recovered question")));
        when(claims.findBySavedQuery_IdOrderByIdAsc(10L)).thenReturn(List.of());
        assertUnavailable();
        String html = page();
        assertTrue(html.contains("Recovered question"));
        assertFalse(html.contains("temporarily unavailable"));
    }

    @Test
    void authenticationAndMissingAccountErrorsRemainAccessRestrictions() throws Exception {
        mvc.perform(get("/history")).andExpect(status().is3xxRedirection());
        when(users.findByUsername("history-test")).thenReturn(Optional.empty());
        mvc.perform(get("/history").session(session)).andExpect(status().isForbidden());
    }

    private String page() throws Exception {
        return page(get("/history"));
    }

    private String page(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.session(session)).andExpect(status().isOk())
                .andExpect(view().name("Html/userhistory")).andReturn().getResponse().getContentAsString();
    }

    private String assertUnavailable() throws Exception {
        var response = mvc.perform(get("/history").session(session)).andExpect(status().isServiceUnavailable())
                .andExpect(view().name("Html/database-error")).andReturn();
        String html = response.getResponse().getContentAsString();
        assertTrue(html.contains("We couldn&#39;t load the requested information") || html.contains("We couldn't load the requested information"));
        assertTrue(html.contains("href=\"/history\""));
        assertTrue(html.contains("Try again"));
        assertFalse(html.contains("No saved questions for this account yet"));
        assertFalse(html.contains("Internal database failure"));
        return html;
    }

    private SavedQuery record(long id, String question) {
        var record = new SavedQuery(question, "Saved answer", user);
        ReflectionTestUtils.setField(record, "id", id);
        return record;
    }

    private DataAccessResourceFailureException databaseFailure() {
        return new DataAccessResourceFailureException("Internal database failure");
    }
}

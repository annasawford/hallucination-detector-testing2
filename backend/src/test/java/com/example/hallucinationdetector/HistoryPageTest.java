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
        return mvc.perform(get("/history").session(session)).andExpect(status().isOk())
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
package com.example.hallucinationdetector;

import com.example.hallucinationdetector.config.AccountAdvice;
import com.example.hallucinationdetector.config.DatabaseErrorHandler;
import com.example.hallucinationdetector.config.SecurityConfig;
import com.example.hallucinationdetector.controller.AuthController;
import com.example.hallucinationdetector.controller.DatabaseAdminController;
import com.example.hallucinationdetector.controller.HistoryController;
import com.example.hallucinationdetector.evaluation.FeverEvaluationService;
import java.io.IOException;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import com.example.hallucinationdetector.model.AppUser;
import com.example.hallucinationdetector.model.SavedQuery;
import com.example.hallucinationdetector.repository.AppUserRepository;
import com.example.hallucinationdetector.repository.ClaimResultRepository;
import com.example.hallucinationdetector.repository.SavedQueryRepository;
import com.example.hallucinationdetector.service.DatabaseRecordService;
import java.util.Optional;
import java.sql.SQLException;
import org.mockito.ArgumentCaptor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.web.context.WebApplicationContext;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Exercises real exception resolution, templates and security with controlled storage failures. */
@SpringBootTest(classes = DatabaseErrorHandlerTest.PageConfiguration.class, properties = {
        "spring.autoconfigure.exclude=org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration,"
                + "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration" })
class DatabaseErrorHandlerTest {
    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    @Import({ AuthController.class, DatabaseAdminController.class, HistoryController.class,
            DatabaseErrorHandler.class, AccountAdvice.class, SecurityConfig.class })
    static class PageConfiguration { }

    @Autowired WebApplicationContext context;
    @Autowired FilterChainProxy securityFilters;
    @MockitoBean AppUserRepository users;
    @MockitoBean SavedQueryRepository questions;
    @MockitoBean ClaimResultRepository claims;
    @MockitoBean DatabaseRecordService records;
    @MockitoBean PasswordEncoder passwords;
    @MockitoBean FeverEvaluationService feverEvaluation;
    private MockMvc mvc;

    @BeforeEach
    void setup() {
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(securityFilters).build();
    }

    @Test
    void databaseRecordLoadingFailureRendersAUsefulPage() throws Exception {
        when(questions.count()).thenThrow(databaseFailure());
        String html = storageError(get("/dbadmin/database").session(login("DB_ADMIN")), "/dbadmin/database");
        assertTrue(html.contains("Database Admin"));
        assertTrue(html.contains("We couldn&#39;t load") || html.contains("We couldn't load"));
    }

    @Test
    void updatedDashboardRendersAnEvaluationReport() throws Exception {
        when(questions.findAll(any(Pageable.class))).thenReturn(Page.empty());
        when(feverEvaluation.evaluate()).thenReturn(new FeverEvaluationService.Report(
                "2026-12-02T00:00:00Z", "test", List.of()));
        mvc.perform(get("/admin").session(login("ADMIN"))).andExpect(status().isOk())
                .andExpect(model().attributeExists("dashboardFeverReport"));
    }

    @Test
    void updatedDashboardStillLoadsWhenEvaluationFilesAreUnavailable() throws Exception {
        when(questions.findAll(any(Pageable.class))).thenReturn(Page.empty());
        when(feverEvaluation.evaluate()).thenThrow(new IOException("Test dataset unavailable"));
        mvc.perform(get("/admin").session(login("ADMIN"))).andExpect(status().isOk())
                .andExpect(model().attribute("dashboardFeverError", "FEVER evaluation results are currently unavailable."));
    }

    @Test
    void dashboardCountFailureRendersAUsefulPage() throws Exception {
        when(users.count()).thenThrow(databaseFailure());
        storageError(get("/admin").session(login("ADMIN")), "/admin");
    }

    @Test
    void failedHistoryDeletionDoesNotReportSuccessOrDeleteTheParent() throws Exception {
        AppUser user = new AppUser("test-user", "unused", "USER");
        ReflectionTestUtils.setField(user, "id", 1L);
        when(users.findByUsername("test-user")).thenReturn(Optional.of(user));
        when(questions.findByIdAndOwner_Id(10L, 1L)).thenReturn(Optional.of(new SavedQuery("Question", "Answer", user)));
        doThrow(databaseFailure()).when(claims).deleteForQuestion(10L);
        var session = login("USER");
        String html = storageError(withCsrf(post("/history/delete/10"), session), "/history");
        assertFalse(html.contains("Question deleted successfully"));
        verify(questions, never()).delete(any(SavedQuery.class));
    }

    @Test
    void databaseAdminTransactionFailureHasASafeReturnLink() throws Exception {
        when(questions.existsById(10L)).thenReturn(true);
        doThrow(new TransactionSystemException("Internal diagnostic detail")).when(claims).deleteForQuestion(10L);
        String html = storageError(withCsrf(post("/dbadmin/delete/saved_query/10"), login("DB_ADMIN")), "/dbadmin/update");
        assertTrue(html.contains("Review your records before trying again"));
        assertFalse(html.contains("Question deleted successfully"));
        verify(questions, never()).deleteById(10L);
    }

    @Test
    void userDeletionLookupFailureIsHandled() throws Exception {
        when(users.findById(10L)).thenThrow(databaseFailure());
        storageError(withCsrf(post("/dbadmin/delete/app_user/10"), login("DB_ADMIN")), "/dbadmin/update");
    }

    @Test
    void registrationLookupFailureKeepsTheRegistrationFormUsable() throws Exception {
        when(users.findByUsername("new-user")).thenThrow(databaseFailure());
        String html = mvc.perform(registration()).andExpect(status().isServiceUnavailable())
                .andExpect(view().name("Html/register")).andReturn().getResponse().getContentAsString();
        assertTrue(html.contains("Account registration is temporarily unavailable. Please try again."));
        assertFalse(html.contains("Internal diagnostic detail") || html.contains("ValidPassword2026!"));
        verifyNoInteractions(passwords);
    }

    @Test
    void registrationSaveFailureUsesTheSameFriendlyFormMessage() throws Exception {
        when(passwords.encode(anyString())).thenReturn("test-hash");
        when(users.save(any(AppUser.class))).thenThrow(databaseFailure());
        mvc.perform(registration()).andExpect(status().isServiceUnavailable())
                .andExpect(view().name("Html/register"))
                .andExpect(model().attribute("error", "Account registration is temporarily unavailable. Please try again."));
    }

    @Test
    void duplicateUsernameRaceReturnsValidationInsteadOfADatabaseError() throws Exception {
        when(passwords.encode(anyString())).thenReturn("test-hash");
        when(users.save(any(AppUser.class))).thenThrow(new DataIntegrityViolationException(
                "Concurrent duplicate", new SQLException("Duplicate username", "23505")));
        mvc.perform(registration()).andExpect(status().isOk()).andExpect(view().name("Html/register"))
                .andExpect(model().attribute("error", "That username is already taken."));
    }

    @Test
    void otherRegistrationConstraintFailuresAreNotMisreportedAsDuplicateUsernames() throws Exception {
        when(passwords.encode(anyString())).thenReturn("test-hash");
        when(users.save(any(AppUser.class))).thenThrow(new DataIntegrityViolationException("Other constraint failure"));
        mvc.perform(registration()).andExpect(status().isServiceUnavailable())
                .andExpect(model().attribute("error", "Account registration is temporarily unavailable. Please try again."));
    }

    @Test
    void registrationFormHasNoRoleSelector() throws Exception {
        String html = mvc.perform(get("/register")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertFalse(html.contains("name=\"role\"") || html.contains("account-type"));
    }

    @Test
    void normalRegistrationWithoutARoleCreatesARegularUser() throws Exception {
        when(passwords.encode(anyString())).thenReturn("test-hash");
        mvc.perform(registration()).andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/login"));
        ArgumentCaptor<AppUser> saved = ArgumentCaptor.forClass(AppUser.class);
        verify(users).save(saved.capture());
        assertEquals("USER", saved.getValue().getRole());
    }

    @Test
    void forgedRoleParametersCannotGrantAdministrativeAccess() throws Exception {
        when(passwords.encode(anyString())).thenReturn("test-hash");
        for (String role : new String[] { "ADMIN", "DB_ADMIN", "UNKNOWN" }) {
            mvc.perform(registration().param("role", role)).andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/login"));
        }
        ArgumentCaptor<AppUser> saved = ArgumentCaptor.forClass(AppUser.class);
        verify(users, times(3)).save(saved.capture());
        assertTrue(saved.getAllValues().stream().allMatch(user -> user.getRole().equals("USER")));
    }

    @Test
    void successfulRecordPageAndAccessRestrictionsStillWork() throws Exception {
        mvc.perform(get("/dbadmin/database").session(login("DB_ADMIN"))).andExpect(status().isOk());
        mvc.perform(get("/dbadmin/database").session(login("USER"))).andExpect(status().isForbidden());
    }

    private MockHttpServletRequestBuilder registration() throws Exception {
        return withCsrf(post("/register").param("username", "new-user")
                .param("password", "ValidPassword2026!").param("confirmPassword", "ValidPassword2026!"), new MockHttpSession());
    }

    private MockHttpServletRequestBuilder withCsrf(MockHttpServletRequestBuilder request, MockHttpSession session) throws Exception {
        var response = mvc.perform(get("/login").session(session)).andExpect(status().isOk()).andReturn();
        CsrfToken token = (CsrfToken) response.getRequest().getAttribute(CsrfToken.class.getName());
        return request.session(session).param(token.getParameterName(), token.getToken());
    }

    private String storageError(MockHttpServletRequestBuilder request, String destination) throws Exception {
        String html = mvc.perform(request).andExpect(status().isServiceUnavailable())
                .andExpect(view().name("Html/database-error")).andReturn().getResponse().getContentAsString();
        assertTrue(html.contains("Unable to complete this request"));
        assertTrue(html.contains("href=\"" + destination + "\""));
        assertFalse(html.contains("Internal diagnostic detail"));
        return html;
    }

    private MockHttpSession login(String role) {
        var principal = User.withUsername("test-user").password("unused").roles(role).build();
        var security = SecurityContextHolder.createEmptyContext();
        security.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()));
        var session = new MockHttpSession();
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, security);
        return session;
    }

    private DataAccessResourceFailureException databaseFailure() {
        return new DataAccessResourceFailureException("Internal diagnostic detail");
    }
}

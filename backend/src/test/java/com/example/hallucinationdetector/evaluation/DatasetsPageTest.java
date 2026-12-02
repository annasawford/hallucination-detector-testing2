package com.example.hallucinationdetector.evaluation;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import com.example.hallucinationdetector.config.AccountAdvice;
import com.example.hallucinationdetector.config.SecurityConfig;
import com.example.hallucinationdetector.controller.DatasetsController;

/** Uses the real template and security filters, rather than mocking the page rendering. */
@SpringBootTest(classes = DatasetsPageTest.PageConfiguration.class, properties = {
        "spring.autoconfigure.exclude=org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration,"
                + "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration" })
class DatasetsPageTest {
    // This feature needs the real web/security/template stack, but no database or external APIs.
    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    @Import({ DatasetsController.class, AccountAdvice.class, SecurityConfig.class,
            FeverDatasetLoader.class, FeverEvaluationService.class })
    static class PageConfiguration { }

    @Autowired WebApplicationContext context;
    @Autowired FilterChainProxy securityFilters;
    private MockMvc mvc;

    @BeforeEach
    void setup() {
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(securityFilters).build();
    }

    @Test
    void adminCanRunAndReadAllTwentyCasesWithRealThymeleaf() throws Exception {
        MockHttpSession session = login("ADMIN");
        var initial = mvc.perform(get("/admin/datasets").session(session))
                .andExpect(status().isOk()).andExpect(view().name("Html/datasets")).andReturn();
        assertTrue(initial.getResponse().getContentAsString().contains("Run Evaluation"));
        CsrfToken csrf = (CsrfToken) initial.getRequest().getAttribute(CsrfToken.class.getName());
        mvc.perform(post("/admin/datasets/evaluate").session(session).param(csrf.getParameterName(), csrf.getToken()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/datasets#evaluation"));
        var response = mvc.perform(get("/admin/datasets").session(session))
                .andExpect(status().isOk()).andReturn();
        String html = response.getResponse().getContentAsString();
        assertTrue(html.contains("14 scored cases"));
        assertTrue(html.contains("Cases needing review"));
        assertTrue(html.contains("Colin Kaepernick"));
        assertTrue(html.contains("Fox 2000 Pictures"));
        assertEquals(14, html.split("<summary>View saved evidence</summary>", -1).length - 1);
        assertEquals(6, html.split("class=\"evaluation-review\"", -1).length - 1);
        assertTrue(html.contains("Incorrect"));
        assertTrue(html.contains("not saved to the database"));
        // A refresh reads the same completed result rather than running another evaluation.
        String refreshed = mvc.perform(get("/admin/datasets").session(session)).andReturn().getResponse().getContentAsString();
        assertEquals(html.substring(html.indexOf("Completed (UTC):")),
                refreshed.substring(refreshed.indexOf("Completed (UTC):")));
    }

    @Test
    void ordinaryUsersCannotAccessEvaluationOrDatasetPage() throws Exception {
        MockHttpSession session = login("USER");
        var blocked = mvc.perform(get("/admin/datasets").session(session))
                .andExpect(status().isForbidden()).andReturn();
        CsrfToken csrf = (CsrfToken) blocked.getRequest().getAttribute(CsrfToken.class.getName());
        // Supply valid CSRF so this rejection specifically verifies the role restriction.
        mvc.perform(post("/admin/datasets/evaluate").session(session)
                .param(csrf.getParameterName(), csrf.getToken())).andExpect(status().isForbidden());
    }

    @Test
    void adminPostRequiresCsrfAndVisitorsMustLogin() throws Exception {
        mvc.perform(post("/admin/datasets/evaluate").session(login("ADMIN")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/admin/datasets")).andExpect(status().is3xxRedirection());
    }

    private MockHttpSession login(String role) {
        var user = User.withUsername("evaluation-test").password("unused").roles(role).build();
        var security = SecurityContextHolder.createEmptyContext();
        security.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, null, user.getAuthorities()));
        var session = new MockHttpSession();
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, security);
        return session;
    }
}

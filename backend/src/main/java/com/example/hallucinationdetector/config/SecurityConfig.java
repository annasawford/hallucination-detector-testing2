package com.example.hallucinationdetector.config;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.http.SessionCreationPolicy;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

/** Decides who can open which pages (users, admins, database admins) and sets up login and logout. */
@Configuration
public class SecurityConfig {

        
            /** Secures the REST API with HTTP Basic authentication instead of the login page. */
        @Bean
        @Order(1)
        public SecurityFilterChain apiSecurityFilterChain(HttpSecurity http) throws Exception {
                http.securityMatcher("/api/**")
                        .csrf(csrf -> csrf.disable())
                        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                        .authorizeHttpRequests(a -> a
                                .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
                                .anyRequest().authenticated())
                        .httpBasic(Customizer.withDefaults());
                return http.build();
    }
        /** Sets public and role-protected routes, login redirects, logout and default CSRF protection. */
        @Bean
        @Order(2)
        public SecurityFilterChain securityFilterChain(HttpSecurity http)
                        throws Exception {

                http.authorizeHttpRequests(access -> access
                                .requestMatchers(
                                                "/admin", "/admin/**", "/Html/admin*")
                                .hasRole("ADMIN")
                                .requestMatchers(
                                                "/dbadmin", "/dbadmin/**", "/Html/dbadmin*")
                                .hasRole("DB_ADMIN")
                                .requestMatchers(
                                                "/login", "/register", "/error",
                                                "/Css/**", "/JavaScript/**", "/Images/**")
                                .permitAll()
                                .anyRequest().authenticated());

                http.formLogin(login -> login
                                .loginPage("/login")
                                .loginProcessingUrl("/login")
                                .successHandler((request, response, authentication) -> {
                                        boolean databaseAdmin = authentication.getAuthorities().stream()
                                                        .anyMatch(authority -> authority.getAuthority()
                                                                        .equals("ROLE_DB_ADMIN"));

                                        boolean admin = authentication.getAuthorities().stream()
                                                        .anyMatch(authority -> authority.getAuthority()
                                                                        .equals("ROLE_ADMIN"));

                                        String destination = "/";

                                        if (databaseAdmin) {
                                                destination = "/dbadmin";
                                        } else if (admin) {
                                                destination = "/admin";
                                        }

                                        response.sendRedirect(request.getContextPath() + destination);
                                })
                                .failureUrl("/login?error")
                                .permitAll());

                http.logout(logout -> logout
                                .logoutSuccessUrl("/login?logout"));

                return http.build();
        }
}

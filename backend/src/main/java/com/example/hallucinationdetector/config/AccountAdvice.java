//adds signed in users username and role to all pages so templetes can show who is logged in
package com.example.hallucinationdetector.config;

import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/** Gives every page the logged-in user's name and role so the page can show them. */
@ControllerAdvice
public class AccountAdvice {
    @ModelAttribute
    public void addAccountDetails(Authentication authentication, Model model) {
        if (authentication == null
                || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            return;
        }

        String role = "User";
//iterate thru roles and stops when db admin is found
        for (var authority : authentication.getAuthorities()) {
            if (authority.getAuthority().equals("ROLE_DB_ADMIN")) {
                role = "Database Admin";
                break;
            }
//admin only needed if no db admin role found
            if (authority.getAuthority().equals("ROLE_ADMIN")) {
                role = "Admin";
            }
        }
//make username and role available to templates
        model.addAttribute("signedInUsername", authentication.getName());
        model.addAttribute("signedInRole", role);
    }
}

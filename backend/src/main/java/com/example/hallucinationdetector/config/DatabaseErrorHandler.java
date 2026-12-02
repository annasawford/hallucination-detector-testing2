package com.example.hallucinationdetector.config;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.TransactionException;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.servlet.ModelAndView;

/** Provides safe responses for otherwise uncaught database and transaction failures. */
@ControllerAdvice
public class DatabaseErrorHandler {
    private static final Logger log = LoggerFactory.getLogger(DatabaseErrorHandler.class);
    private final AccountAdvice accounts;

    public DatabaseErrorHandler(AccountAdvice accounts) {
        this.accounts = accounts;
    }

    /** Keep database details in the log and offer a safe GET destination, never a repeated POST. */
    @ExceptionHandler({ DataAccessException.class, TransactionException.class })
    public ModelAndView handleDatabaseFailure(Exception failure, HttpServletRequest request,
                                              Authentication authentication) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        log.error("Database operation failed for {} {}", request.getMethod(), path, failure);
        ModelAndView response;
        if (path.equals("/register")) {
            response = new ModelAndView("Html/register");
            response.addObject("error", "Account registration is temporarily unavailable. Please try again.");
        } else {
            boolean reading = request.getMethod().equals("GET");
            response = new ModelAndView("Html/database-error");
            response.addObject("databaseErrorMessage", reading
                    ? "We couldn't load the requested information. Please try again."
                    : "We couldn't confirm whether the change was saved. Review your records before trying again.");
            response.addObject("retryPath", request.getContextPath() + returnPath(path));
            response.addObject("retryLabel", reading ? "Try again" : "Return to page");
        }
        var accountModel = new ExtendedModelMap();
        accounts.addAccountDetails(authentication, accountModel);
        response.addAllObjects(accountModel);
        response.setStatus(HttpStatus.SERVICE_UNAVAILABLE);
        return response;
    }

    /** Use fixed application routes rather than accepting a return URL from user input. */
    private String returnPath(String path) {
        if (path.equals("/history") || path.startsWith("/history/")) return "/history";
        if (path.equals("/dbadmin/update") || path.startsWith("/dbadmin/update/")
                || path.startsWith("/dbadmin/delete/")) return "/dbadmin/update";
        if (path.equals("/dbadmin") || path.startsWith("/dbadmin/")) return "/dbadmin/database";
        if (path.equals("/admin") || path.startsWith("/admin/")) return "/admin";
        return "/";
    }
}

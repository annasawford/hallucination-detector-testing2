package com.example.hallucinationdetector.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;

/** Keeps legacy verification URLs compatible with the current question workflow. */
@Controller
public class VerificationController {
    /** Old bookmarks open the supported question form. */
    @GetMapping("/verify")
    public String form() {
        return "redirect:/";
    }

    /** Preserve POST parameters and reuse /submit's validation, modes and history persistence. */
    @PostMapping("/verify")
    public String verify() {
        return "forward:/submit";
    }
}

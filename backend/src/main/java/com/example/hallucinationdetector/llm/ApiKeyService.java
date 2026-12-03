package com.example.hallucinationdetector.llm;

import org.springframework.stereotype.Service;

/** Stores an admin-provided Gemini key only for the lifetime of this application. */
@Service
public class ApiKeyService {
    private volatile String temporaryKey;

    /** Validates and stores the temporary override in memory, not in PostgreSQL. */
    public void setKey(String key) {
        if (key == null || key.isBlank()) {
            throw new IllegalArgumentException("API key cannot be blank.");
        }
        temporaryKey = key.trim();
    }

    /** Returns the temporary key, or null when no override has been set. */
    public String getKey() {
        return temporaryKey;
    }

    /** Checks whether the current run has a nonblank key override. */
    public boolean hasTemporaryKey() {
        return temporaryKey != null && !temporaryKey.isBlank();
    }

    /** Removes the override so LLMClient can fall back to its configured key. */
    public void clearKey() {
        temporaryKey = null;
    }
}

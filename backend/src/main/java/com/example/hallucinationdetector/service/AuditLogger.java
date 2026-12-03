
package com.example.hallucinationdetector.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Records security and admin events in the log. */
@Service
public class AuditLogger {

    private static final Logger logger =
            LoggerFactory.getLogger(AuditLogger.class);

    public void log(String message) {
        logger.info("AUDIT: {}", message);
    }
}

package com.example.hallucinationdetector;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Entry point. Converts a failed database connection at start-up into a short,
 * readable console message that tells the operator what to check.
 */
@SpringBootApplication
public class HallucinationdetectorApplication {
    public static void main(String[] args) {
        try {
            SpringApplication.run(HallucinationdetectorApplication.class, args);
        } catch (Throwable failure) {
            if (isDatabaseFailure(failure)) {
                System.err.println(databaseHelpMessage(failure));
                System.exit(1);
            }
            throw failure;
        }
    }

    /** Looks through the cause chain for a SQL, JDBC, Hibernate or Hikari error. */
    static boolean isDatabaseFailure(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            String type = cause.getClass().getName();
            String message = String.valueOf(cause.getMessage());

            if (type.startsWith("java.sql.")
                    || type.startsWith("org.postgresql.")
                    || type.startsWith("org.hibernate.")
                    || type.startsWith("com.zaxxer.hikari.")
                    || message.contains("JDBC connection")) {
                return true;
            }
            if (cause.getCause() == cause) {
                break;
            }
        }
        return false;
    }

    /** Builds the explanation printed when the database cannot be reached. */
    static String databaseHelpMessage(Throwable failure) {
        Throwable root = failure;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }

        return System.lineSeparator()
                + "=====================================================" + System.lineSeparator()
                + " DATABASE CONNECTION FAILED - the app was not started" + System.lineSeparator()
                + "=====================================================" + System.lineSeparator()
                + " Reason : " + root.getMessage() + System.lineSeparator()
                + " Check  : 1. PostgreSQL is running (default port 5432)" + System.lineSeparator()
                + "          2. The database 'hallucination_db' exists" + System.lineSeparator()
                + "          3. DB_USERNAME / DB_PASSWORD are set and correct" + System.lineSeparator()
                + "          4. DB_URL is correct if you are not using localhost" + System.lineSeparator()
                + " See README.md, section 'Database configuration'." + System.lineSeparator();
    }
}
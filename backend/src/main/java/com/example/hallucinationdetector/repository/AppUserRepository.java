package com.example.hallucinationdetector.repository;

import com.example.hallucinationdetector.model.AppUser;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** Reads and saves user accounts in the database. */
public interface AppUserRepository extends JpaRepository<AppUser, Long> {

    /** Looks up an account for login, registration checks and resolving the current user. */
    Optional<AppUser> findByUsername(String username);

    /** Supports the check that prevents removal of the final database administrator. */
    long countByRole(String role);
}

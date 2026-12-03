package com.example.hallucinationdetector.repository;

import com.example.hallucinationdetector.model.AppUser;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** Reads and saves user accounts in the database. */
public interface AppUserRepository extends JpaRepository<AppUser, Long> {

    Optional<AppUser> findByUsername(String username);

    long countByRole(String role);
}

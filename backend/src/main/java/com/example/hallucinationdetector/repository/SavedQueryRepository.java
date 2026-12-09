package com.example.hallucinationdetector.repository;

import com.example.hallucinationdetector.model.SavedQuery;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

/** Reads and saves saved questions in the database. */
public interface SavedQueryRepository
        extends JpaRepository<SavedQuery, Long> {
    /** Retrieves one account's history, newest first. */
    List<SavedQuery> findByOwner_IdOrderByCreatedAtDesc(Long ownerId);
    /** Searches question text without including another account's records. */
    List<SavedQuery> findByOwner_IdAndQuestionContainingIgnoreCaseOrderByCreatedAtDesc(
            Long ownerId, String question);
    /** Requires the record ID and owner ID to match before a user can delete their question. */
    Optional<SavedQuery> findByIdAndOwner_Id(Long id, Long ownerId);
}

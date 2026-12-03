package com.example.hallucinationdetector.repository;

import com.example.hallucinationdetector.model.ClaimResult;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Reads and saves claim results in the database. */
public interface ClaimResultRepository
        extends JpaRepository<ClaimResult, Long> {

    /** Counts one verdict type for the live administrator statistics. */
    long countByVerdict(String verdict);

    /** Retrieves a question's stored claim details in ID order. */
    java.util.List<ClaimResult> findBySavedQuery_IdOrderByIdAsc(Long savedQueryId);

    /** Deletes child claims using a bound question ID; callers provide the transaction. */
    @Modifying
    @Query("delete from ClaimResult result where result.savedQuery.id = :questionId")
    void deleteForQuestion(@Param("questionId") Long questionId);
}

package br.com.lasanhaspec.carservice.repository;

import br.com.lasanhaspec.carservice.domain.models.Comments;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface CommentsRepository extends JpaRepository<Comments, Long> {

    @Query("""
            SELECT c
            FROM Comments c
            JOIN FETCH c.user
            LEFT JOIN FETCH c.parentComment p
            LEFT JOIN FETCH p.user
            WHERE c.chronicIssue.id = :chronicIssueId
            ORDER BY c.createdAt ASC
            """)
    List<Comments> findByChronicIssueIdOrderByCreatedAtAsc(@Param("chronicIssueId") Long chronicIssueId);
}
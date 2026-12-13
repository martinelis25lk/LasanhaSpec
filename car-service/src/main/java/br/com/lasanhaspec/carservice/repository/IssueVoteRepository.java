package br.com.lasanhaspec.carservice.repository;


import br.com.lasanhaspec.carservice.domain.enums.VoteType;
import br.com.lasanhaspec.carservice.domain.models.IssueVote;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface IssueVoteRepository extends JpaRepository<IssueVote, Long> {

    Optional<IssueVote> findByIssueIdAndUserId(Long issueId, Long userId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE IssueVote v
            SET v.voteType = :newVoteType
            WHERE v.id = :voteId AND v.voteType = :expectedVoteType
            """)
    int updateVoteTypeIfMatches(
            @Param("voteId") Long voteId,
            @Param("expectedVoteType") VoteType expectedVoteType,
            @Param("newVoteType") VoteType newVoteType
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM IssueVote v WHERE v.id = :voteId AND v.voteType = :expectedVoteType")
    int deleteByIdAndVoteType(
            @Param("voteId") Long voteId,
            @Param("expectedVoteType") VoteType expectedVoteType
    );

}

package br.com.lasanhaspec.carservice.repository;


import br.com.lasanhaspec.carservice.domain.enums.IssueStatus;
import br.com.lasanhaspec.carservice.domain.models.ChronicIssue;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface ChronicIssueRepository extends JpaRepository<ChronicIssue, Long> {

    List<ChronicIssue> findByVehicleCatalogModelIdAndStatus(Long vehicleCatalogModelId, IssueStatus status);

    List<ChronicIssue> findByVehicleCatalogModelIdAndStatusIn(Long vehicleCatalogModelId, Collection<IssueStatus> statuses);

    List<ChronicIssue> findByStatus(IssueStatus status);

    @Query("""
            SELECT ci
            FROM Chronic_Issues ci
            JOIN FETCH ci.vehicleCatalogModel m
            WHERE ci.status = :status
            ORDER BY m.id ASC
            """)
    List<ChronicIssue> findByStatusWithVehicleCatalogModel(@Param("status") IssueStatus status);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
            UPDATE chronic_issues
            SET useful_votes = useful_votes + 1,
                status = CASE
                    WHEN status = 'PENDING' AND useful_votes + 1 >= 10 THEN 'IN_REVIEW'
                    ELSE status
                END
            WHERE id = :issueId
            """, nativeQuery = true)
    int incrementUsefulVotes(@Param("issueId") Long issueId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
            UPDATE chronic_issues
            SET not_useful_votes = not_useful_votes + 1
            WHERE id = :issueId
            """, nativeQuery = true)
    int incrementNotUsefulVotes(@Param("issueId") Long issueId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
            UPDATE chronic_issues
            SET useful_votes = GREATEST(useful_votes - 1, 0)
            WHERE id = :issueId
            """, nativeQuery = true)
    int decrementUsefulVotes(@Param("issueId") Long issueId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
            UPDATE chronic_issues
            SET not_useful_votes = GREATEST(not_useful_votes - 1, 0)
            WHERE id = :issueId
            """, nativeQuery = true)
    int decrementNotUsefulVotes(@Param("issueId") Long issueId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
            UPDATE chronic_issues
            SET useful_votes = GREATEST(useful_votes - 1, 0),
                not_useful_votes = not_useful_votes + 1
            WHERE id = :issueId
            """, nativeQuery = true)
    int swapUsefulToNotUseful(@Param("issueId") Long issueId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
            UPDATE chronic_issues
            SET not_useful_votes = GREATEST(not_useful_votes - 1, 0),
                useful_votes = useful_votes + 1,
                status = CASE
                    WHEN status = 'PENDING' AND useful_votes + 1 >= 10 THEN 'IN_REVIEW'
                    ELSE status
                END
            WHERE id = :issueId
            """, nativeQuery = true)
    int swapNotUsefulToUseful(@Param("issueId") Long issueId);

}

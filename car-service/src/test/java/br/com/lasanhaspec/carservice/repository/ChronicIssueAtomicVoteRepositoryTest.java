package br.com.lasanhaspec.carservice.repository;

import br.com.lasanhaspec.carservice.domain.enums.IssueSeverity;
import br.com.lasanhaspec.carservice.domain.enums.IssueStatus;
import br.com.lasanhaspec.carservice.domain.enums.Role;
import br.com.lasanhaspec.carservice.domain.enums.VoteType;
import br.com.lasanhaspec.carservice.domain.models.ChronicIssue;
import br.com.lasanhaspec.carservice.domain.models.IssueVote;
import br.com.lasanhaspec.carservice.domain.models.User;
import br.com.lasanhaspec.carservice.domain.models.VehicleCatalogModel;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:atomic_vote_test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;NON_KEYWORDS=YEAR",
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.database-platform=org.hibernate.dialect.PostgreSQLDialect"
})
class ChronicIssueAtomicVoteRepositoryTest {

    @Autowired
    private ChronicIssueRepository chronicIssueRepository;

    @Autowired
    private IssueVoteRepository issueVoteRepository;

    @Autowired
    private VehicleCatalogRepository vehicleCatalogRepository;

    @Autowired
    private UserRepository userRepository;

    private ChronicIssue createIssue(int useful, int notUseful, IssueStatus status) {
        VehicleCatalogModel model = new VehicleCatalogModel();
        model.setBrand("Volkswagen");
        model.setModel("Golf GTI");
        model.setYear(2016);
        model = vehicleCatalogRepository.saveAndFlush(model);

        ChronicIssue issue = new ChronicIssue();
        issue.setVehicleCatalogModel(model);
        issue.setTitle("Bomba dagua");
        issue.setDescription("Vazamento na carcaca da bomba");
        issue.setSeverity(IssueSeverity.HIGH);
        issue.setUsefulVotes(useful);
        issue.setNotUsefulVotes(notUseful);
        issue.setOccurrences(0);
        issue.setStatus(status);
        return chronicIssueRepository.saveAndFlush(issue);
    }

    @Test
    void shouldIncrementAndPromotePendingIssueAtTenUsefulVotes() {
        ChronicIssue issue = createIssue(9, 0, IssueStatus.PENDING);

        int rows = chronicIssueRepository.incrementUsefulVotes(issue.getId());
        assertEquals(1, rows);

        ChronicIssue reloaded = chronicIssueRepository.findById(issue.getId()).orElseThrow();
        assertEquals(10, reloaded.getUsefulVotes());
        assertEquals(IssueStatus.IN_REVIEW, reloaded.getStatus());
    }

    @Test
    void shouldSwapAndDecrementCountersSafelyWithoutGoingNegative() {
        ChronicIssue issue = createIssue(1, 0, IssueStatus.APPROVED);

        chronicIssueRepository.swapUsefulToNotUseful(issue.getId());
        ChronicIssue afterSwapToNotUseful = chronicIssueRepository.findById(issue.getId()).orElseThrow();
        assertEquals(0, afterSwapToNotUseful.getUsefulVotes());
        assertEquals(1, afterSwapToNotUseful.getNotUsefulVotes());
        assertEquals(IssueStatus.APPROVED, afterSwapToNotUseful.getStatus());

        chronicIssueRepository.decrementUsefulVotes(issue.getId());
        ChronicIssue afterFloorCheck = chronicIssueRepository.findById(issue.getId()).orElseThrow();
        assertEquals(0, afterFloorCheck.getUsefulVotes());

        chronicIssueRepository.swapNotUsefulToUseful(issue.getId());
        ChronicIssue afterSwapBack = chronicIssueRepository.findById(issue.getId()).orElseThrow();
        assertEquals(1, afterSwapBack.getUsefulVotes());
        assertEquals(0, afterSwapBack.getNotUsefulVotes());
    }

    @Test
    void shouldConditionallyUpdateAndDeleteIssueVote() {
        ChronicIssue issue = createIssue(1, 0, IssueStatus.APPROVED);

        User voter = new User();
        voter.setEmail("voter@test.com");
        voter.setPassword("hashed-password");
        voter.setUsername("voter");
        voter.setRole(Role.ROLE_USER);
        voter = userRepository.saveAndFlush(voter);

        IssueVote vote = new IssueVote();
        vote.setIssue(issue);
        vote.setUserId(voter.getId());
        vote.setVoteType(VoteType.USEFUL);
        vote = issueVoteRepository.saveAndFlush(vote);

        assertEquals(0, issueVoteRepository.updateVoteTypeIfMatches(vote.getId(), VoteType.NOT_USEFUL, VoteType.USEFUL));
        assertEquals(1, issueVoteRepository.updateVoteTypeIfMatches(vote.getId(), VoteType.USEFUL, VoteType.NOT_USEFUL));

        IssueVote updated = issueVoteRepository.findById(vote.getId()).orElseThrow();
        assertEquals(VoteType.NOT_USEFUL, updated.getVoteType());

        assertEquals(0, issueVoteRepository.deleteByIdAndVoteType(vote.getId(), VoteType.USEFUL));
        assertEquals(1, issueVoteRepository.deleteByIdAndVoteType(vote.getId(), VoteType.NOT_USEFUL));
        assertTrue(issueVoteRepository.findById(vote.getId()).isEmpty());
    }
}

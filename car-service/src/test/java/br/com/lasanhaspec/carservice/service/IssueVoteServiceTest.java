package br.com.lasanhaspec.carservice.service;

import br.com.lasanhaspec.carservice.domain.enums.IssueStatus;
import br.com.lasanhaspec.carservice.domain.enums.VoteType;
import br.com.lasanhaspec.carservice.domain.models.ChronicIssue;
import br.com.lasanhaspec.carservice.domain.models.IssueVote;
import br.com.lasanhaspec.carservice.domain.models.User;
import br.com.lasanhaspec.carservice.exception.BusinessException;
import br.com.lasanhaspec.carservice.exception.ResourceNotFoundException;
import br.com.lasanhaspec.carservice.repository.ChronicIssueRepository;
import br.com.lasanhaspec.carservice.repository.IssueVoteRepository;
import br.com.lasanhaspec.carservice.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentMatchers;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class IssueVoteServiceTest {

    @Mock
    private IssueVoteRepository issueVoteRepository;

    @Mock
    private ChronicIssueRepository chronicIssueRepository;

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private IssueVoteService issueVoteService;

    @Test
    void shouldCreateUsefulVoteAtomicallyWhenUserHasNotVotedYet() {
        Long issueId = 1L;
        String email = "user@test.com";

        ChronicIssue issue = new ChronicIssue();
        issue.setId(issueId);
        issue.setStatus(IssueStatus.PENDING);

        User user = new User();
        user.setId(10L);
        user.setEmail(email);

        when(chronicIssueRepository.findById(issueId)).thenReturn(Optional.of(issue));
        when(userRepository.findByEmail(email)).thenReturn(Optional.of(user));
        when(issueVoteRepository.findByIssueIdAndUserId(issueId, 10L)).thenReturn(Optional.empty());

        issueVoteService.vote(issueId, email, VoteType.USEFUL);

        verify(issueVoteRepository).saveAndFlush(ArgumentMatchers.any(IssueVote.class));
        verify(chronicIssueRepository).incrementUsefulVotes(issueId);
        verify(chronicIssueRepository, never()).save(any());
    }

    @Test
    void shouldCreateNotUsefulVoteAtomicallyWhenUserHasNotVotedYet() {
        Long issueId = 1L;
        String email = "user@test.com";

        ChronicIssue issue = new ChronicIssue();
        issue.setId(issueId);

        User user = new User();
        user.setId(10L);
        user.setEmail(email);

        when(chronicIssueRepository.findById(issueId)).thenReturn(Optional.of(issue));
        when(userRepository.findByEmail(email)).thenReturn(Optional.of(user));
        when(issueVoteRepository.findByIssueIdAndUserId(issueId, 10L)).thenReturn(Optional.empty());

        issueVoteService.vote(issueId, email, VoteType.NOT_USEFUL);

        verify(issueVoteRepository).saveAndFlush(ArgumentMatchers.any(IssueVote.class));
        verify(chronicIssueRepository).incrementNotUsefulVotes(issueId);
        verify(chronicIssueRepository, never()).save(any());
    }

    @Test
    void shouldHandleConcurrentDuplicateInsertWithoutIncrementingCounters() {
        Long issueId = 1L;
        String email = "user@test.com";

        ChronicIssue issue = new ChronicIssue();
        issue.setId(issueId);

        User user = new User();
        user.setId(10L);
        user.setEmail(email);

        when(chronicIssueRepository.findById(issueId)).thenReturn(Optional.of(issue));
        when(userRepository.findByEmail(email)).thenReturn(Optional.of(user));
        when(issueVoteRepository.findByIssueIdAndUserId(issueId, 10L)).thenReturn(Optional.empty());
        when(issueVoteRepository.saveAndFlush(any(IssueVote.class)))
                .thenThrow(new DataIntegrityViolationException("uk_issue_vote_user"));

        assertThrows(
                BusinessException.class,
                () -> issueVoteService.vote(issueId, email, VoteType.USEFUL)
        );

        verify(chronicIssueRepository, never()).incrementUsefulVotes(any());
        verify(chronicIssueRepository, never()).incrementNotUsefulVotes(any());
        verify(chronicIssueRepository, never()).save(any());
    }

    @Test
    void shouldThrowWhenUserVotesSameWayTwice() {
        Long issueId = 1L;
        String email = "user@test.com";

        ChronicIssue issue = new ChronicIssue();
        issue.setId(issueId);
        issue.setStatus(IssueStatus.PENDING);

        User user = new User();
        user.setId(2L);
        user.setEmail(email);

        IssueVote existingVote = new IssueVote();
        existingVote.setId(99L);
        existingVote.setUserId(2L);
        existingVote.setVoteType(VoteType.USEFUL);

        when(chronicIssueRepository.findById(issueId)).thenReturn(Optional.of(issue));
        when(userRepository.findByEmail(email)).thenReturn(Optional.of(user));
        when(issueVoteRepository.findByIssueIdAndUserId(issueId, 2L)).thenReturn(Optional.of(existingVote));

        assertThrows(
                BusinessException.class,
                () -> issueVoteService.vote(issueId, email, VoteType.USEFUL)
        );

        verify(issueVoteRepository, never()).updateVoteTypeIfMatches(any(), any(), any());
        verify(chronicIssueRepository, never()).swapUsefulToNotUseful(any());
        verify(chronicIssueRepository, never()).save(any());
    }

    @Test
    void shouldChangeVoteFromUsefulToNotUsefulAtomically() {
        Long issueId = 1L;
        String email = "user@test.com";

        ChronicIssue issue = new ChronicIssue();
        issue.setId(issueId);

        User user = new User();
        user.setId(2L);
        user.setEmail(email);

        IssueVote existingVote = new IssueVote();
        existingVote.setId(77L);
        existingVote.setUserId(2L);
        existingVote.setVoteType(VoteType.USEFUL);

        when(chronicIssueRepository.findById(issueId)).thenReturn(Optional.of(issue));
        when(userRepository.findByEmail(email)).thenReturn(Optional.of(user));
        when(issueVoteRepository.findByIssueIdAndUserId(issueId, 2L)).thenReturn(Optional.of(existingVote));
        when(issueVoteRepository.updateVoteTypeIfMatches(77L, VoteType.USEFUL, VoteType.NOT_USEFUL)).thenReturn(1);

        issueVoteService.vote(issueId, email, VoteType.NOT_USEFUL);

        verify(issueVoteRepository).updateVoteTypeIfMatches(77L, VoteType.USEFUL, VoteType.NOT_USEFUL);
        verify(chronicIssueRepository).swapUsefulToNotUseful(issueId);
        verify(chronicIssueRepository, never()).save(any());
    }

    @Test
    void shouldChangeVoteFromNotUsefulToUsefulAtomically() {
        Long issueId = 1L;
        String email = "user@test.com";

        ChronicIssue issue = new ChronicIssue();
        issue.setId(issueId);

        User user = new User();
        user.setId(2L);
        user.setEmail(email);

        IssueVote existingVote = new IssueVote();
        existingVote.setId(78L);
        existingVote.setUserId(2L);
        existingVote.setVoteType(VoteType.NOT_USEFUL);

        when(chronicIssueRepository.findById(issueId)).thenReturn(Optional.of(issue));
        when(userRepository.findByEmail(email)).thenReturn(Optional.of(user));
        when(issueVoteRepository.findByIssueIdAndUserId(issueId, 2L)).thenReturn(Optional.of(existingVote));
        when(issueVoteRepository.updateVoteTypeIfMatches(78L, VoteType.NOT_USEFUL, VoteType.USEFUL)).thenReturn(1);

        issueVoteService.vote(issueId, email, VoteType.USEFUL);

        verify(issueVoteRepository).updateVoteTypeIfMatches(78L, VoteType.NOT_USEFUL, VoteType.USEFUL);
        verify(chronicIssueRepository).swapNotUsefulToUseful(issueId);
        verify(chronicIssueRepository, never()).save(any());
    }

    @Test
    void shouldAbortSwapWhenConcurrentUpdateAlreadyChangedVote() {
        Long issueId = 1L;
        String email = "user@test.com";

        ChronicIssue issue = new ChronicIssue();
        issue.setId(issueId);

        User user = new User();
        user.setId(2L);
        user.setEmail(email);

        IssueVote existingVote = new IssueVote();
        existingVote.setId(77L);
        existingVote.setUserId(2L);
        existingVote.setVoteType(VoteType.USEFUL);

        when(chronicIssueRepository.findById(issueId)).thenReturn(Optional.of(issue));
        when(userRepository.findByEmail(email)).thenReturn(Optional.of(user));
        when(issueVoteRepository.findByIssueIdAndUserId(issueId, 2L)).thenReturn(Optional.of(existingVote));
        when(issueVoteRepository.updateVoteTypeIfMatches(77L, VoteType.USEFUL, VoteType.NOT_USEFUL)).thenReturn(0);

        assertThrows(
                BusinessException.class,
                () -> issueVoteService.vote(issueId, email, VoteType.NOT_USEFUL)
        );

        verify(chronicIssueRepository, never()).swapUsefulToNotUseful(any());
    }

    @Test
    void shouldRemoveVoteAndDecrementAtomically() {
        Long issueId = 1L;
        String email = "user@test.com";

        User user = new User();
        user.setId(2L);
        user.setEmail(email);

        IssueVote existingVote = new IssueVote();
        existingVote.setId(88L);
        existingVote.setUserId(2L);
        existingVote.setVoteType(VoteType.USEFUL);

        when(chronicIssueRepository.existsById(issueId)).thenReturn(true);
        when(userRepository.findByEmail(email)).thenReturn(Optional.of(user));
        when(issueVoteRepository.findByIssueIdAndUserId(issueId, 2L)).thenReturn(Optional.of(existingVote));
        when(issueVoteRepository.deleteByIdAndVoteType(88L, VoteType.USEFUL)).thenReturn(1);

        issueVoteService.removeVote(issueId, email);

        verify(chronicIssueRepository).decrementUsefulVotes(issueId);
        verify(chronicIssueRepository, never()).decrementNotUsefulVotes(any());
    }

    @Test
    void shouldThrowWhenIssueDoesNotExist() {
        Long issueId = 999L;
        String email = "user@test.com";

        when(chronicIssueRepository.findById(issueId)).thenReturn(Optional.empty());

        assertThrows(
                ResourceNotFoundException.class,
                () -> issueVoteService.vote(issueId, email, VoteType.USEFUL)
        );

        verify(issueVoteRepository, never()).saveAndFlush(any());
        verify(chronicIssueRepository, never()).incrementUsefulVotes(any());
        verify(chronicIssueRepository, never()).save(any());
    }

    @Test
    void shouldThrowWhenUserDoesNotExist() {
        Long issueId = 1L;
        String email = "missing@test.com";

        ChronicIssue issue = new ChronicIssue();
        issue.setId(issueId);

        when(chronicIssueRepository.findById(issueId)).thenReturn(Optional.of(issue));
        when(userRepository.findByEmail(email)).thenReturn(Optional.empty());

        assertThrows(
                ResourceNotFoundException.class,
                () -> issueVoteService.vote(issueId, email, VoteType.USEFUL)
        );

        verify(issueVoteRepository, never()).saveAndFlush(any());
        verify(chronicIssueRepository, never()).incrementUsefulVotes(any());
        verify(chronicIssueRepository, never()).save(any());
    }
}

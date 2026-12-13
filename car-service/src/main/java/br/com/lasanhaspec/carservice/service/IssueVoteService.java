package br.com.lasanhaspec.carservice.service;


import br.com.lasanhaspec.carservice.domain.enums.VoteType;
import br.com.lasanhaspec.carservice.domain.models.ChronicIssue;
import br.com.lasanhaspec.carservice.domain.models.IssueVote;
import br.com.lasanhaspec.carservice.domain.models.User;
import br.com.lasanhaspec.carservice.exception.BusinessException;
import br.com.lasanhaspec.carservice.exception.ResourceNotFoundException;
import br.com.lasanhaspec.carservice.repository.ChronicIssueRepository;
import br.com.lasanhaspec.carservice.repository.IssueVoteRepository;
import br.com.lasanhaspec.carservice.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
public class IssueVoteService {

    private final IssueVoteRepository issueVoteRepository;
    private final ChronicIssueRepository chronicIssueRepository;
    private final UserRepository userRepository;
    private static final Logger log = LoggerFactory.getLogger(IssueVoteService.class);

    public IssueVoteService(IssueVoteRepository issueVoteRepository,
                            ChronicIssueRepository chronicIssueRepository,
                            UserRepository userRepository) {
        this.issueVoteRepository = issueVoteRepository;
        this.chronicIssueRepository = chronicIssueRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public void vote(Long issueId, String email, VoteType voteType) {
        ChronicIssue chronicIssue = chronicIssueRepository.findById(issueId)
                .orElseThrow(() -> new ResourceNotFoundException("Issue not found"));

        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        Long userId = user.getId();

        Optional<IssueVote> existingVote =
                issueVoteRepository.findByIssueIdAndUserId(issueId, userId);

        if (existingVote.isEmpty()) {
            IssueVote newIssueVote = new IssueVote();
            newIssueVote.setIssue(chronicIssue);
            newIssueVote.setUserId(userId);
            newIssueVote.setVoteType(voteType);

            try {
                issueVoteRepository.saveAndFlush(newIssueVote);
            } catch (DataIntegrityViolationException ex) {
                log.warn("Concurrent duplicate vote detected for issue {} by user {}", issueId, userId);
                throw new BusinessException("You have already voted on this issue");
            }

            if (voteType == VoteType.USEFUL) {
                chronicIssueRepository.incrementUsefulVotes(issueId);
            } else {
                chronicIssueRepository.incrementNotUsefulVotes(issueId);
            }
            return;
        }

        IssueVote vote = existingVote.get();
        VoteType previousType = vote.getVoteType();

        if (previousType == voteType) {
            throw new BusinessException("You have already voted this way on this issue");
        }

        int updated = issueVoteRepository.updateVoteTypeIfMatches(vote.getId(), previousType, voteType);
        if (updated == 0) {
            log.warn("Concurrent vote change detected for issue {} by user {}", issueId, userId);
            throw new BusinessException("You have already voted this way on this issue");
        }

        if (previousType == VoteType.USEFUL) {
            chronicIssueRepository.swapUsefulToNotUseful(issueId);
        } else {
            chronicIssueRepository.swapNotUsefulToUseful(issueId);
        }
    }

    @Transactional
    public void removeVote(Long issueId, String email) {
        if (!chronicIssueRepository.existsById(issueId)) {
            throw new ResourceNotFoundException("Issue not found");
        }

        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        IssueVote vote = issueVoteRepository.findByIssueIdAndUserId(issueId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Vote not found"));

        VoteType previousType = vote.getVoteType();
        int deleted = issueVoteRepository.deleteByIdAndVoteType(vote.getId(), previousType);
        if (deleted == 0) {
            return;
        }

        if (previousType == VoteType.USEFUL) {
            chronicIssueRepository.decrementUsefulVotes(issueId);
        } else {
            chronicIssueRepository.decrementNotUsefulVotes(issueId);
        }
    }
}


// voto individual
// IssueVote
// -- issue
// -- userId
// -- voteType


//agregador estatistico
// ChronicIssue
//-- usefulVotes
// notUsefulVotes


//testar
// contador nao negativo
//troca de voto ajusta os dois lados
//voto dupplicado nao cria nova linha
// voto novo incrementa corretamente?
//remoção de voto decrementa


// voto novo
//troca de voto
//voto igual ao anterior
// usuario inexistente ou issue inexistente

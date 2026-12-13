package br.com.lasanhaspec.carservice.service;

import br.com.lasanhaspec.carservice.domain.models.ChronicIssue;
import br.com.lasanhaspec.carservice.domain.models.Comments;
import br.com.lasanhaspec.carservice.domain.models.User;
import br.com.lasanhaspec.carservice.domain.enums.Role;
import br.com.lasanhaspec.carservice.dto.CommentDTO;
import br.com.lasanhaspec.carservice.dto.CreateCommentsDTO;
import br.com.lasanhaspec.carservice.exception.BusinessException;
import br.com.lasanhaspec.carservice.exception.ResourceNotFoundException;
import br.com.lasanhaspec.carservice.repository.ChronicIssueRepository;
import br.com.lasanhaspec.carservice.repository.CommentsRepository;
import br.com.lasanhaspec.carservice.repository.UserRepository;
import br.com.lasanhaspec.carservice.repository.UserVehicleRepository;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class CommentsService {

    private final CommentsRepository commentRepository;
    private final ChronicIssueRepository chronicIssueRepository;
    private final UserRepository userRepository;
    private final UserVehicleRepository userVehicleRepository;

    public CommentsService(CommentsRepository commentRepository,
                          ChronicIssueRepository chronicIssueRepository,
                          UserRepository userRepository,
                          UserVehicleRepository userVehicleRepository) {
        this.commentRepository = commentRepository;
        this.chronicIssueRepository = chronicIssueRepository;
        this.userRepository = userRepository;
        this.userVehicleRepository = userVehicleRepository;
    }

    public Long createComment(Long chronicIssueId, CreateCommentsDTO dto, String email) {

        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        ChronicIssue issue = chronicIssueRepository.findById(chronicIssueId)
                .orElseThrow(() -> new ResourceNotFoundException("Chronic issue not found"));

        Comments comment = new Comments();
        comment.setChronicIssue(issue);
        comment.setUser(user);
        comment.setContent(dto.getContent());

        if (dto.getParentCommentId() != null) {
            Comments parent = commentRepository.findById(dto.getParentCommentId())
                    .orElseThrow(() -> new ResourceNotFoundException("Parent comment not found"));

            if (!parent.getChronicIssue().getId().equals(chronicIssueId)) {
                throw new BusinessException("Parent comment does not belong to this chronic issue");
            }
            // comentarios encadeados: qualquer comentario pode ser pai de uma resposta,
            // permitindo discussoes paralelas em N niveis de profundidade
            comment.setParentComment(parent);
        }

        return commentRepository.save(comment).getId();
    }

    public List<CommentDTO> listComments(Long chronicIssueId) {
        return listComments(chronicIssueId, null);
    }

    public List<CommentDTO> listComments(Long chronicIssueId, String requesterEmail) {

        ChronicIssue issue = chronicIssueRepository.findById(chronicIssueId)
                .orElseThrow(() -> new ResourceNotFoundException("Chronic issue not found"));

        User requester = requesterEmail == null
                ? null
                : userRepository.findByEmail(requesterEmail).orElse(null);

        List<Comments> all = commentRepository.findByChronicIssueIdOrderByCreatedAtAsc(chronicIssueId);

        Set<Long> authorIds = all.stream()
                .map(Comments::getUser)
                .filter(Objects::nonNull)
                .map(User::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        Set<Long> ownerUserIds = (authorIds.isEmpty() || issue.getVehicleCatalogModel() == null)
                ? Set.of()
                : userVehicleRepository.findOwnerUserIdsByVehicleCatalogModelIdAndUserIdIn(
                        issue.getVehicleCatalogModel().getId(),
                        authorIds
                );

        // agrupa comentarios pelo id do pai (null = raiz), para montar a arvore em N niveis
        Map<Long, List<Comments>> childrenByParentId = all.stream()
                .filter(c -> c.getParentComment() != null)
                .collect(Collectors.groupingBy(c -> c.getParentComment().getId()));

        List<Comments> roots = all.stream().filter(c -> c.getParentComment() == null).toList();

        return roots.stream()
                .map(root -> buildTree(root, childrenByParentId, requester, ownerUserIds))
                .toList();
    }

    private CommentDTO buildTree(
            Comments comment,
            Map<Long, List<Comments>> childrenByParentId,
            User requester,
            Set<Long> ownerUserIds
    ) {
        CommentDTO dto = toDTO(comment, requester, ownerUserIds);
        List<Comments> children = childrenByParentId.getOrDefault(comment.getId(), List.of());
        List<CommentDTO> replies = children.stream()
                .map(child -> buildTree(child, childrenByParentId, requester, ownerUserIds))
                .collect(Collectors.toList());
        dto.setReplies(replies);
        return dto;
    }

    public void deleteComment(Long commentId, String email) {

        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        Comments comment = commentRepository.findById(commentId)
                .orElseThrow(() -> new ResourceNotFoundException("Comment not found"));

        boolean isAuthor = comment.getUser().getId().equals(user.getId());
        boolean isAdmin = user.getRole() == Role.ROLE_ADMIN;

        if (!isAuthor && !isAdmin) {
            throw new BusinessException("You can only delete your own comments");
        }

        commentRepository.delete(comment);
    }

    private CommentDTO toDTO(Comments comment, User requester, Set<Long> ownerUserIds) {
        CommentDTO dto = new CommentDTO();
        dto.setId(comment.getId());
        dto.setAuthorId(comment.getUser().getId());
        dto.setAuthorName(comment.getUser().getFullName());
        dto.setAuthorUsername(resolveHandle(comment.getUser()));
        dto.setContent(comment.getContent());
        dto.setCreatedAt(comment.getCreatedAt());
        dto.setOwnsVehicle(ownerUserIds.contains(comment.getUser().getId()));

        boolean isAuthor = requester != null && Objects.equals(comment.getUser().getId(), requester.getId());
        boolean isAdmin = requester != null && requester.getRole() == Role.ROLE_ADMIN;
        dto.setCanDelete(isAuthor || isAdmin);

        if (comment.getParentComment() != null) {
            dto.setParentAuthorUsername(resolveHandle(comment.getParentComment().getUser()));
        }

        return dto;
    }

    private String resolveHandle(User user) {
        if (user == null) {
            return null;
        }
        String handle = user.getHandle();
        if (handle != null && !handle.isBlank()) {
            return handle;
        }
        return user.getId() != null ? "usuario_" + user.getId() : "usuario";
    }
}
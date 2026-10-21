// repository/UserBadgeRepository.java
package br.com.lasanhaspec.carservice.repository;

import br.com.lasanhaspec.carservice.domain.models.UserBadge;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface UserBadgeRepository extends JpaRepository<UserBadge, Long> {

    List<UserBadge> findByUserId(Long userId);

    boolean existsByUserIdAndBadge_Code(Long userId, br.com.lasanhaspec.carservice.domain.enums.BadgeCode code);
}
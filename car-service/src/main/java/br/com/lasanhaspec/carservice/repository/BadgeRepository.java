// repository/BadgeRepository.java
package br.com.lasanhaspec.carservice.repository;

import br.com.lasanhaspec.carservice.domain.enums.BadgeCode;
import br.com.lasanhaspec.carservice.domain.models.Badge;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface BadgeRepository extends JpaRepository<Badge, Long> {

    Optional<Badge> findByCode(BadgeCode code);
}
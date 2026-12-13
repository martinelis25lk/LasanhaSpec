package br.com.lasanhaspec.carservice.repository;

import br.com.lasanhaspec.carservice.domain.models.UserVehicle;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface UserVehicleRepository extends JpaRepository<UserVehicle, Long> {

    Optional<UserVehicle> findById(Long id);

    @Query(
            value = """
                    SELECT uv
                    FROM UserVehicle uv
                    JOIN FETCH uv.vehicleCatalogModel
                    WHERE uv.active = true
                      AND EXISTS (
                          SELECT 1 FROM VehicleImage img WHERE img.userVehicle = uv
                      )
                    """,
            countQuery = """
                    SELECT COUNT(uv)
                    FROM UserVehicle uv
                    WHERE uv.active = true
                      AND EXISTS (
                          SELECT 1 FROM VehicleImage img WHERE img.userVehicle = uv
                      )
                    """
    )
    Page<UserVehicle> findFeedVehiclesWithImages(Pageable pageable);

    boolean existsByUserIdAndVehicleCatalogModelId(Long userId, Long vehicleCatalogModelId);

    @Query("""
            SELECT DISTINCT uv.userId
            FROM UserVehicle uv
            WHERE uv.vehicleCatalogModel.id = :modelId
              AND uv.userId IN :userIds
            """)
    Set<Long> findOwnerUserIdsByVehicleCatalogModelIdAndUserIdIn(
            @Param("modelId") Long modelId,
            @Param("userIds") Collection<Long> userIds
    );

    List<UserVehicle> findByUserId(Long id);
}

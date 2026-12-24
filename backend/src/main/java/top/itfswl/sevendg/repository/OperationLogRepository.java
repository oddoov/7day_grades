package top.itfswl.sevendg.repository;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import top.itfswl.sevendg.entity.OperationLogEntity;

import java.util.List;

public interface OperationLogRepository extends JpaRepository<OperationLogEntity, Long> {
    java.util.Optional<OperationLogEntity> findFirstByOperatorUserIdAndFeatureOrderByIdDesc(Long userId, String feature);
    List<OperationLogEntity> findByFeatureAndStatus(String feature, String status);

    @Query("""
            select log from OperationLogEntity log
            where (:feature is null or log.feature = :feature)
              and (:status is null or log.status = :status)
            order by log.createdAt desc
            """)
    List<OperationLogEntity> findRecent(@Param("feature") String feature,
                                        @Param("status") String status,
                                        Pageable pageable);
}

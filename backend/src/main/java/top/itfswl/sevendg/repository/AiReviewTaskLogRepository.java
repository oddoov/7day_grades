package top.itfswl.sevendg.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import top.itfswl.sevendg.entity.AiReviewTaskLogEntity;

import java.util.List;

public interface AiReviewTaskLogRepository extends JpaRepository<AiReviewTaskLogEntity, Long> {

    List<AiReviewTaskLogEntity> findByAiReviewTaskIdOrderByCreatedAtAsc(Long aiReviewTaskId);
}

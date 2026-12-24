package top.itfswl.sevendg.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import top.itfswl.sevendg.entity.AiReviewResultEntity;

import java.util.List;

public interface AiReviewResultRepository extends JpaRepository<AiReviewResultEntity, Long> {

    List<AiReviewResultEntity> findByAiReviewTaskIdOrderByUpdatedAtDesc(Long aiReviewTaskId);
}

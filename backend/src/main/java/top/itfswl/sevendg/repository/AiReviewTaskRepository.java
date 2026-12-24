package top.itfswl.sevendg.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import top.itfswl.sevendg.entity.AiReviewTaskEntity;

import java.util.List;

public interface AiReviewTaskRepository extends JpaRepository<AiReviewTaskEntity, Long> {

    List<AiReviewTaskEntity> findByCreatedByUserIdOrderByUpdatedAtDesc(Long createdByUserId);
}

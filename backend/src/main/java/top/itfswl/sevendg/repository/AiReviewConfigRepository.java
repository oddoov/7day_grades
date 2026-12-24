package top.itfswl.sevendg.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import top.itfswl.sevendg.entity.AiReviewConfigEntity;

import java.util.Optional;

public interface AiReviewConfigRepository extends JpaRepository<AiReviewConfigEntity, Long> {

    Optional<AiReviewConfigEntity> findByProviderCode(String providerCode);
}

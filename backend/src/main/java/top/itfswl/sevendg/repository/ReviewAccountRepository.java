package top.itfswl.sevendg.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import top.itfswl.sevendg.entity.ReviewAccountEntity;

import java.util.List;

public interface ReviewAccountRepository extends JpaRepository<ReviewAccountEntity, Long> {

    List<ReviewAccountEntity> findByOwnerUserIdOrderByUpdatedAtDesc(Long ownerUserId);
}

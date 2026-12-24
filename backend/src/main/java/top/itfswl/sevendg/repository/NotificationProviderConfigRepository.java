package top.itfswl.sevendg.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import top.itfswl.sevendg.entity.NotificationProviderConfigEntity;

public interface NotificationProviderConfigRepository extends JpaRepository<NotificationProviderConfigEntity, Long> {
}

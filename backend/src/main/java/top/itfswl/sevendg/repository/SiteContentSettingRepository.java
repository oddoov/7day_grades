package top.itfswl.sevendg.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import top.itfswl.sevendg.entity.SiteContentSettingEntity;

import java.util.Optional;

public interface SiteContentSettingRepository extends JpaRepository<SiteContentSettingEntity, Long> {

    Optional<SiteContentSettingEntity> findTopByOrderByIdAsc();
}

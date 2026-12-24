package top.itfswl.sevendg.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import top.itfswl.sevendg.entity.SiteAssetEntity;
import java.util.List;

public interface SiteAssetRepository extends JpaRepository<SiteAssetEntity, String> {
    interface AssetVersion {
        String getKind();
        String getRevision();
    }
    @Query("select a.kind as kind, a.revision as revision from SiteAssetEntity a")
    List<AssetVersion> findVersions();
}

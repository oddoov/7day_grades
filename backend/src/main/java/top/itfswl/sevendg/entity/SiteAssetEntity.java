package top.itfswl.sevendg.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.LocalDateTime;

@Entity
@Table(name = "site_assets")
@Getter
@Setter
public class SiteAssetEntity {
    @Id
    @Column(length = 16)
    private String kind;
    @Lob
    @Column(name = "image_data", nullable = false, columnDefinition = "MEDIUMBLOB")
    private byte[] imageData;
    @Column(nullable = false, length = 64)
    private String revision;
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}

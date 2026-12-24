package top.itfswl.sevendg.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@Entity
@Table(name = "site_content_settings")
public class SiteContentSettingEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "brand_name_zh", length = 64)
    private String brandNameZh;

    @Column(name = "brand_name_en", length = 64)
    private String brandNameEn;

    @Column(name = "sidebar_subtitle", length = 255)
    private String sidebarSubtitle;

    @Column(name = "login_eyebrow", length = 64)
    private String loginEyebrow;

    @Column(name = "login_title", length = 255)
    private String loginTitle;

    @Column(name = "login_description", length = 500)
    private String loginDescription;

    @Column(name = "dashboard_eyebrow", length = 64)
    private String dashboardEyebrow;

    @Column(name = "dashboard_title", length = 255)
    private String dashboardTitle;

    @Column(name = "dashboard_description", length = 500)
    private String dashboardDescription;

    @Column(name = "overview_title", length = 128)
    private String overviewTitle;

    @Column(name = "overview_description", length = 500)
    private String overviewDescription;

    @Column(name = "auth_title", length = 128)
    private String authTitle;

    @Column(name = "auth_description", length = 500)
    private String authDescription;

    @Column(name = "notify_title", length = 128)
    private String notifyTitle;

    @Column(name = "notify_description", length = 500)
    private String notifyDescription;

    @Column(name = "miniapp_title", length = 128)
    private String miniappTitle;

    @Column(name = "miniapp_description", length = 500)
    private String miniappDescription;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    public void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    public void onUpdate() {
        updatedAt = LocalDateTime.now();
    }
}

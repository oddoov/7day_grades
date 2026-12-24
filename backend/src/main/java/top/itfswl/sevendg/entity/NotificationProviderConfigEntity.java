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
import top.itfswl.sevendg.enums.SmtpProviderType;

import java.time.LocalDateTime;

@Getter
@Setter
@Entity
@Table(name = "notification_provider_configs")
public class NotificationProviderConfigEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "provider_type", nullable = false, length = 32)
    private String providerType;

    @Column(name = "provider_name", nullable = false, length = 64)
    private String providerName;

    @Column(name = "smtp_host", length = 128)
    private String smtpHost;

    @Column(name = "smtp_port")
    private Integer smtpPort;

    @Column(name = "smtp_username", length = 128)
    private String smtpUsername;

    @Column(name = "smtp_password", length = 255)
    private String smtpPassword;

    @Column(name = "sender_name", length = 128)
    private String senderName;

    @Column(name = "sender_email", length = 128)
    private String senderEmail;

    @Column(nullable = false)
    private boolean enabled;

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

    public SmtpProviderType toProviderType() {
        try {
            return SmtpProviderType.valueOf(providerType);
        } catch (Exception ex) {
            return SmtpProviderType.CUSTOM;
        }
    }
}

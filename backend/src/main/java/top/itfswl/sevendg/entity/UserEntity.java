package top.itfswl.sevendg.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import top.itfswl.sevendg.enums.RoleType;

import java.time.LocalDateTime;

@Getter
@Setter
@Entity
@Table(name = "users")
public class UserEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 64)
    private String username;

    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    @Column(name = "display_name", nullable = false, length = 64)
    private String displayName;

    @Column(length = 128)
    private String email;

    @Column(length = 32)
    private String phone;

    @Column(name = "wechat_openid", unique = true, length = 128)
    private String wechatOpenid;

    @Column(name = "wechat_unionid", length = 128)
    private String wechatUnionid;

    @Column(name = "wechat_nickname", length = 128)
    private String wechatNickname;

    @Column(name = "wechat_avatar_url", length = 512)
    private String wechatAvatarUrl;

    @Column(name = "wechat_bound_at")
    private LocalDateTime wechatBoundAt;

    @Column(name = "wechat_discipline_notice_enabled", nullable = false)
    private boolean wechatDisciplineNoticeEnabled = false;

    @Column(name = "wechat_subscribed_at")
    private LocalDateTime wechatSubscribedAt;

    @Column(name = "wechat_grade_notice_enabled", nullable = false)
    private boolean wechatGradeNoticeEnabled = false;

    @Column(name = "wechat_grade_subscribed_at")
    private LocalDateTime wechatGradeSubscribedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "role_type", nullable = false, length = 32)
    private RoleType roleType;

    @Column(name = "student_id")
    private Long studentId;

    @Column(name = "managed_class_room_id")
    private Long managedClassRoomId;

    @Column(name = "feature_permissions", length = 1000)
    private String featurePermissions;

    @Column(nullable = false)
    private boolean enabled = true;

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

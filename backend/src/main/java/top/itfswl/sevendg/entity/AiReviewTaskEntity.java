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
import top.itfswl.sevendg.enums.AiReviewTaskMode;
import top.itfswl.sevendg.enums.AiReviewTaskStatus;

import java.time.LocalDateTime;

@Getter
@Setter
@Entity
@Table(name = "ai_review_tasks")
public class AiReviewTaskEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "review_account_id", nullable = false)
    private Long reviewAccountId;

    @Column(name = "created_by_user_id", nullable = false)
    private Long createdByUserId;

    @Column(name = "exam_guid", nullable = false, length = 128)
    private String examGuid;

    @Column(name = "exam_name", nullable = false, length = 128)
    private String examName;

    @Column(name = "subject_name", nullable = false, length = 64)
    private String subjectName;

    @Column(name = "task_code", length = 64)
    private String taskCode;

    @Column(name = "teacher_guid", length = 128)
    private String teacherGuid;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private AiReviewTaskMode mode = AiReviewTaskMode.MANUAL_AI;

    @Column(name = "review_url", length = 512)
    private String reviewUrl;

    @Column(name = "yj_type", nullable = false, length = 32)
    private String yjType = "yj";

    @Column(name = "review_mode", nullable = false)
    private Integer reviewMode = 0;

    @Column(name = "direction", nullable = false, length = 16)
    private String direction = "1";

    @Column(name = "current_view_index", nullable = false)
    private Integer currentViewIndex = 0;

    @Column(name = "max_scripts", nullable = false)
    private Integer maxScripts = 0;

    @Column(name = "total_score", precision = 10, scale = 2)
    private java.math.BigDecimal totalScore = java.math.BigDecimal.ZERO;

    @Column(name = "rubric_text", columnDefinition = "TEXT")
    private String rubricText;

    @Column(name = "last_message", length = 255)
    private String lastMessage;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private AiReviewTaskStatus status = AiReviewTaskStatus.PENDING;

    @Column(name = "total_scripts", nullable = false)
    private Integer totalScripts = 0;

    @Column(name = "processed_scripts", nullable = false)
    private Integer processedScripts = 0;

    @Column(name = "failed_scripts", nullable = false)
    private Integer failedScripts = 0;

    @Column(name = "started_at")
    private LocalDateTime startedAt;

    @Column(name = "finished_at")
    private LocalDateTime finishedAt;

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

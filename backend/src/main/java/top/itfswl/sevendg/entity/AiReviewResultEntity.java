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

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Setter
@Entity
@Table(name = "ai_review_results")
public class AiReviewResultEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "ai_review_task_id", nullable = false)
    private Long aiReviewTaskId;

    @Column(name = "region_guid", length = 128)
    private String regionGuid;

    @Column(name = "response_guid", length = 128)
    private String responseGuid;

    @Column(name = "script_id")
    private Integer scriptId;

    @Column(name = "view_index")
    private Integer viewIndex;

    @Column(name = "image_url", columnDefinition = "TEXT")
    private String imageUrl;

    @Column(name = "submit_success", nullable = false)
    private boolean submitSuccess;

    @Column(name = "submit_message", length = 255)
    private String submitMessage;

    @Column(name = "student_code", length = 64)
    private String studentCode;

    @Column(name = "student_name", length = 64)
    private String studentName;

    @Column(name = "class_name", length = 64)
    private String className;

    @Column(name = "suggested_score", precision = 6, scale = 2)
    private BigDecimal suggestedScore;

    @Column(name = "final_score", precision = 6, scale = 2)
    private BigDecimal finalScore;

    @Column(name = "plagiarism_flag", nullable = false)
    private boolean plagiarismFlag;

    @Column(name = "plagiarism_reason", length = 255)
    private String plagiarismReason;

    @Column(name = "copied_segments", columnDefinition = "TEXT")
    private String copiedSegments;

    @Column(name = "review_comment", columnDefinition = "TEXT")
    private String reviewComment;

    @Column(name = "rubric_breakdown", columnDefinition = "TEXT")
    private String rubricBreakdown;

    @Column(name = "source_payload_json", columnDefinition = "LONGTEXT")
    private String sourcePayloadJson;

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

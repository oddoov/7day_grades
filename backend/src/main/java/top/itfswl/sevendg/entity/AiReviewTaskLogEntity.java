package top.itfswl.sevendg.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@Entity
@Table(name = "ai_review_task_logs")
public class AiReviewTaskLogEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "ai_review_task_id", nullable = false)
    private Long aiReviewTaskId;

    @Column(name = "level", nullable = false, length = 16)
    private String level = "INFO";

    @Column(name = "message", nullable = false, length = 500)
    private String message;

    @Column(name = "view_index")
    private Integer viewIndex;

    @Column(name = "region_guid", length = 128)
    private String regionGuid;

    @Column(name = "score", precision = 6, scale = 2)
    private java.math.BigDecimal score;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @PrePersist
    public void onCreate() {
        createdAt = LocalDateTime.now();
    }
}

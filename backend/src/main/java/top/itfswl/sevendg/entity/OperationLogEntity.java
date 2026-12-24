package top.itfswl.sevendg.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@Entity
@Table(name = "operation_logs")
public class OperationLogEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "operator_user_id")
    private Long operatorUserId;

    @Column(name = "operator_username", length = 64)
    private String operatorUsername;

    @Column(name = "operator_display_name", length = 64)
    private String operatorDisplayName;

    @Column(name = "feature", nullable = false, length = 64)
    private String feature;

    @Column(name = "action", nullable = false, length = 128)
    private String action;

    @Column(name = "status", nullable = false, length = 32)
    private String status;

    @Lob
    @Column(name = "request_summary", columnDefinition = "TEXT")
    private String requestSummary;

    @Lob
    @Column(name = "result_summary", columnDefinition = "TEXT")
    private String resultSummary;

    @Lob
    @Column(name = "raw_log", columnDefinition = "MEDIUMTEXT")
    private String rawLog;

    @Lob
    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Lob
    @Column(name = "result_json", columnDefinition = "MEDIUMTEXT")
    private String resultJson;

    @Column(name = "duration_ms")
    private Long durationMs;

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

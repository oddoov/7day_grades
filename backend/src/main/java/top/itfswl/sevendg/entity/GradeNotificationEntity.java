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
@Table(name = "grade_notifications")
public class GradeNotificationEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "exam_id")
    private Long examId;

    @Column(name = "exam_score_id")
    private Long examScoreId;

    @Column(name = "student_id")
    private Long studentId;

    @Column(name = "recipient_user_id")
    private Long recipientUserId;

    @Column(name = "recipient_role", length = 32)
    private String recipientRole;

    @Column(name = "exam_name", nullable = false, length = 128)
    private String examName;

    @Column(name = "class_name", length = 64)
    private String className;

    @Column(name = "student_name", length = 64)
    private String studentName;

    @Column(name = "student_code", length = 64)
    private String studentCode;

    @Column(name = "subject_key", length = 32)
    private String subjectKey;

    @Column(name = "subject_label", length = 32)
    private String subjectLabel;

    @Column(name = "score_text", length = 64)
    private String scoreText;

    @Column(name = "rank_text", length = 128)
    private String rankText;

    @Column(name = "title", nullable = false, length = 128)
    private String title;

    @Column(name = "message", nullable = false, length = 1000)
    private String message;

    @Column(name = "mini_program_status", length = 32)
    private String miniProgramStatus;

    @Column(name = "mini_program_template_id", length = 128)
    private String miniProgramTemplateId;

    @Column(name = "mini_program_sent_at")
    private LocalDateTime miniProgramSentAt;

    @Column(name = "mini_program_error", length = 512)
    private String miniProgramError;

    @Column(name = "created_by_user_id")
    private Long createdByUserId;

    @Column(name = "created_by_name", length = 64)
    private String createdByName;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @PrePersist
    public void onCreate() {
        createdAt = LocalDateTime.now();
    }
}

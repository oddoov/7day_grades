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
import top.itfswl.sevendg.enums.ExamType;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Getter
@Setter
@Entity
@Table(name = "exams")
public class ExamEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "exam_name", nullable = false, length = 128)
    private String examName;

    @Column(name = "exam_type", nullable = false, length = 32)
    private String examType;

    @Column(name = "grade_name", nullable = false, length = 64)
    private String gradeName;

    @Column(name = "exam_date", nullable = false)
    private LocalDate examDate;

    @Column(name = "external_guid", length = 128)
    private String externalGuid;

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

    public ExamType toExamTypeOrDefault() {
        try {
            return ExamType.valueOf(examType);
        } catch (Exception ex) {
            return ExamType.CUSTOM;
        }
    }
}

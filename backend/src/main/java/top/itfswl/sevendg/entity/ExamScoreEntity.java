package top.itfswl.sevendg.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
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
@Table(name = "exam_scores")
public class ExamScoreEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "exam_id", nullable = false)
    private ExamEntity exam;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "student_id", nullable = false)
    private StudentEntity student;

    @Column(name = "student_code_snapshot", length = 64)
    private String studentCodeSnapshot;

    @Column(name = "student_name_snapshot", length = 64)
    private String studentNameSnapshot;

    @Column(name = "class_name_snapshot", length = 64)
    private String classNameSnapshot;

    @Column(name = "chinese_score", precision = 6, scale = 2)
    private BigDecimal chineseScore;

    @Column(name = "math_score", precision = 6, scale = 2)
    private BigDecimal mathScore;

    @Column(name = "english_score", precision = 6, scale = 2)
    private BigDecimal englishScore;

    @Column(name = "physics_score", precision = 6, scale = 2)
    private BigDecimal physicsScore;

    @Column(name = "chemistry_score", precision = 6, scale = 2)
    private BigDecimal chemistryScore;

    @Column(name = "biology_score", precision = 6, scale = 2)
    private BigDecimal biologyScore;

    @Column(name = "history_score", precision = 6, scale = 2)
    private BigDecimal historyScore;

    @Column(name = "politics_score", precision = 6, scale = 2)
    private BigDecimal politicsScore;

    @Column(name = "geography_score", precision = 6, scale = 2)
    private BigDecimal geographyScore;

    @Column(name = "total_score", precision = 8, scale = 2)
    private BigDecimal totalScore;

    @Column(name = "class_rank")
    private Integer classRank;

    @Column(name = "grade_rank")
    private Integer gradeRank;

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

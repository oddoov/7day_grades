package top.itfswl.sevendg.repository;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import top.itfswl.sevendg.entity.GradeNotificationEntity;

import java.util.List;

public interface GradeNotificationRepository extends JpaRepository<GradeNotificationEntity, Long> {

    @Query("""
            select notice from GradeNotificationEntity notice
            where (:recipientUserId is null or notice.recipientUserId = :recipientUserId)
            order by notice.createdAt desc
            """)
    List<GradeNotificationEntity> findRecent(@Param("recipientUserId") Long recipientUserId,
                                             Pageable pageable);

    boolean existsByExamIdAndStudentIdAndRecipientUserIdAndSubjectKey(Long examId,
                                                                      Long studentId,
                                                                      Long recipientUserId,
                                                                      String subjectKey);
}

package top.itfswl.sevendg.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import top.itfswl.sevendg.entity.ExamScoreEntity;

import java.util.List;
import java.util.Optional;

public interface ExamScoreRepository extends JpaRepository<ExamScoreEntity, Long> {

    @Query(value = """
            select id from exam_scores
            where exam_id = :examId
              and student_id = :studentId
            limit 1
            """, nativeQuery = true)
    Optional<Long> findIdByExamIdAndStudentId(@Param("examId") Long examId,
                                              @Param("studentId") Long studentId);

    @Query("""
            select es from ExamScoreEntity es
            join fetch es.student s
            where es.id = :id
            """)
    Optional<ExamScoreEntity> findWithStudentById(@Param("id") Long id);

    @Query("""
            select es from ExamScoreEntity es
            join fetch es.student s
            where es.exam.id = :examId
              and es.student.id = :studentId
            """)
    Optional<ExamScoreEntity> findByExamIdAndStudentId(@Param("examId") Long examId,
                                                       @Param("studentId") Long studentId);

    @Query("""
            select es from ExamScoreEntity es
            join fetch es.student s
            where es.exam.id = :examId
            """)
    List<ExamScoreEntity> findByExamId(@Param("examId") Long examId);

    @Query("""
            select es from ExamScoreEntity es
            join fetch es.student s
            where es.exam.id = :examId
              and s.studentCode = :studentCode
            """)
    Optional<ExamScoreEntity> findByExamIdAndStudentCode(@Param("examId") Long examId,
                                                         @Param("studentCode") String studentCode);

    @Query("""
            select es from ExamScoreEntity es
            join fetch es.exam e
            join fetch es.student s
            join fetch s.classRoom c
            where (:classCode is null or c.classCode = :classCode)
              and (:examName is null or e.examName = :examName)
            order by e.examDate desc, s.studentCode asc
            """)
    List<ExamScoreEntity> findForList(@Param("classCode") String classCode,
                                      @Param("examName") String examName);

    @Query("""
            select es from ExamScoreEntity es
            join fetch es.exam e
            join fetch es.student s
            join fetch s.classRoom c
            where c.id = :managedClassRoomId
              and (:classCode is null or c.classCode = :classCode)
              and (:examName is null or e.examName = :examName)
            order by e.examDate desc, s.studentCode asc
            """)
    List<ExamScoreEntity> findForTeacher(@Param("managedClassRoomId") Long managedClassRoomId,
                                         @Param("classCode") String classCode,
                                         @Param("examName") String examName);

    @Query("""
            select es from ExamScoreEntity es
            join fetch es.exam e
            join fetch es.student s
            join fetch s.classRoom c
            where s.parentUserId = :parentUserId
              and (:examName is null or e.examName = :examName)
            order by e.examDate desc, s.studentCode asc
            """)
    List<ExamScoreEntity> findForParent(@Param("parentUserId") Long parentUserId,
                                        @Param("examName") String examName);

    @Query("""
            select es from ExamScoreEntity es
            join fetch es.exam e
            join fetch es.student s
            join fetch s.classRoom c
            where s.id = :studentId
              and (:examName is null or e.examName = :examName)
            order by e.examDate desc, s.studentCode asc
            """)
    List<ExamScoreEntity> findForStudentId(@Param("studentId") Long studentId,
                                           @Param("examName") String examName);

    @Query("""
            select es from ExamScoreEntity es
            join fetch es.exam e
            join fetch es.student s
            join fetch s.classRoom c
            where s.studentCode = :studentCode
            order by e.examDate asc
            """)
    List<ExamScoreEntity> findByStudentCode(@Param("studentCode") String studentCode);
}

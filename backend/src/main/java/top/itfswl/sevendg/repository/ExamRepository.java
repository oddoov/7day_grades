package top.itfswl.sevendg.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import top.itfswl.sevendg.entity.ExamEntity;

import java.util.Optional;

public interface ExamRepository extends JpaRepository<ExamEntity, Long> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select e from ExamEntity e where e.id = :id")
    Optional<ExamEntity> findForPublicationById(@org.springframework.data.repository.query.Param("id") Long id);
    @org.springframework.data.jpa.repository.Query("select e from ExamEntity e where exists (select s.id from ExamScoreEntity s where s.exam = e) order by e.examDate desc, e.id desc")
    java.util.List<ExamEntity> findWithScores();

    Optional<ExamEntity> findByExamName(String examName);

    Optional<ExamEntity> findByExternalGuid(String externalGuid);
}

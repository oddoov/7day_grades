package top.itfswl.sevendg.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import top.itfswl.sevendg.entity.GradePublicationEntity;

import java.util.List;
import java.util.Optional;

public interface GradePublicationRepository extends JpaRepository<GradePublicationEntity, Long> {
    Optional<GradePublicationEntity> findByExam_Id(Long examId);

    boolean existsByExam_Id(Long examId);

    @org.springframework.data.jpa.repository.Query("select p.exam.id from GradePublicationEntity p")
    List<Long> findPublishedExamIds();
}

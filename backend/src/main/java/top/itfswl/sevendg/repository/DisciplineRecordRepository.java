package top.itfswl.sevendg.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import top.itfswl.sevendg.entity.DisciplineRecordEntity;

import java.util.List;
import java.util.Optional;

public interface DisciplineRecordRepository extends JpaRepository<DisciplineRecordEntity, Long> {

    @Query("""
            select r from DisciplineRecordEntity r
            join fetch r.student s
            join fetch r.classRoom c
            where (:classCode is null or c.classCode = :classCode)
              and (:studentId is null or s.id = :studentId)
            order by r.occurredAt desc, r.id desc
            """)
    List<DisciplineRecordEntity> findVisible(@Param("classCode") String classCode,
                                             @Param("studentId") Long studentId);

    @Query("""
            select r from DisciplineRecordEntity r
            join fetch r.student s
            join fetch r.classRoom c
            where c.classCode = :classCode
            order by r.occurredAt desc, r.id desc
            """)
    List<DisciplineRecordEntity> findByClassCode(@Param("classCode") String classCode);

    @Query("""
            select r from DisciplineRecordEntity r
            join fetch r.student s
            join fetch r.classRoom c
            where s.id = :studentId
            order by r.occurredAt desc, r.id desc
            """)
    List<DisciplineRecordEntity> findByStudentId(@Param("studentId") Long studentId);

    @Query("""
            select r from DisciplineRecordEntity r
            join fetch r.student s
            join fetch r.classRoom c
            where r.id = :recordId
            """)
    Optional<DisciplineRecordEntity> findWithStudentAndClassRoomById(@Param("recordId") Long recordId);
}

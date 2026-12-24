package top.itfswl.sevendg.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import top.itfswl.sevendg.entity.DisciplineNotificationEntity;

import java.util.List;

public interface DisciplineNotificationRepository extends JpaRepository<DisciplineNotificationEntity, Long> {

    @Query("""
            select n from DisciplineNotificationEntity n
            join fetch n.disciplineRecord r
            join fetch r.student s
            join fetch r.classRoom c
            where n.recipientUserId = :userId
            order by n.createdAt desc, n.id desc
            """)
    List<DisciplineNotificationEntity> findByRecipientUserId(@Param("userId") Long userId);

    @Query("""
            select n from DisciplineNotificationEntity n
            join fetch n.disciplineRecord r
            join fetch r.student s
            join fetch r.classRoom c
            where c.classCode = :classCode
            order by n.createdAt desc, n.id desc
            """)
    List<DisciplineNotificationEntity> findByClassCode(@Param("classCode") String classCode);

    @Query("""
            select n from DisciplineNotificationEntity n
            join fetch n.disciplineRecord r
            join fetch r.student s
            join fetch r.classRoom c
            order by n.createdAt desc, n.id desc
            """)
    List<DisciplineNotificationEntity> findAllRecent();

    List<DisciplineNotificationEntity> findByDisciplineRecordId(Long disciplineRecordId);

    void deleteByDisciplineRecordId(Long disciplineRecordId);
}

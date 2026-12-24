package top.itfswl.sevendg.repository;

import jakarta.transaction.Transactional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import top.itfswl.sevendg.entity.StudyGroupMemberEntity;

import java.util.List;

public interface StudyGroupMemberRepository extends JpaRepository<StudyGroupMemberEntity, Long> {

    @Query("""
            select gm from StudyGroupMemberEntity gm
            join fetch gm.studyGroup g
            join fetch gm.student s
            join fetch s.classRoom c
            where g.id in :groupIds
            """)
    List<StudyGroupMemberEntity> findByGroupIds(@Param("groupIds") List<Long> groupIds);

    @Modifying
    @Transactional
    @Query("delete from StudyGroupMemberEntity gm where gm.studyGroup.id = :studyGroupId")
    void deleteByStudyGroupId(@Param("studyGroupId") Long studyGroupId);
}

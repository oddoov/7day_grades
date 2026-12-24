package top.itfswl.sevendg.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import top.itfswl.sevendg.entity.StudyGroupEntity;

import java.util.List;

public interface StudyGroupRepository extends JpaRepository<StudyGroupEntity, Long> {

    @Query("""
            select sg from StudyGroupEntity sg
            join fetch sg.classRoom c
            where c.classCode = :classCode
            order by sg.groupName asc
            """)
    List<StudyGroupEntity> findByClassCode(@Param("classCode") String classCode);

    @Query("""
            select sg from StudyGroupEntity sg
            join fetch sg.classRoom c
            where c.classCode = :classCode
              and sg.groupName = :groupName
            """)
    StudyGroupEntity findOneByClassCodeAndGroupName(@Param("classCode") String classCode,
                                                    @Param("groupName") String groupName);

    boolean existsByClassRoomIdAndGroupName(Long classRoomId, String groupName);

    void deleteById(Long id);
}

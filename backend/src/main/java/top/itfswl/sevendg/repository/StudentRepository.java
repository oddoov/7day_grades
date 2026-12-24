package top.itfswl.sevendg.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import top.itfswl.sevendg.entity.StudentEntity;

import java.util.List;
import java.util.Optional;

public interface StudentRepository extends JpaRepository<StudentEntity, Long> {

    @Query("""
            select s from StudentEntity s
            join fetch s.classRoom c
            order by c.gradeName asc, c.className asc, s.studentName asc
            """)
    List<StudentEntity> findAllWithClassRoom();

    @Query("""
            select s from StudentEntity s
            join fetch s.classRoom c
            where c.classCode = :classCode
              and s.studentName in :names
            """)
    List<StudentEntity> findByClassCodeAndNames(@Param("classCode") String classCode,
                                                @Param("names") List<String> names);

    @Query("""
            select s from StudentEntity s
            join fetch s.classRoom c
            where c.classCode = :classCode
            order by s.studentName asc
            """)
    List<StudentEntity> findByClassCode(@Param("classCode") String classCode);

    @Query("""
            select s from StudentEntity s
            join fetch s.classRoom c
            where c.classCode = :classCode
              and s.studentName = :studentName
            order by s.id asc
            """)
    List<StudentEntity> findByClassCodeAndStudentName(@Param("classCode") String classCode,
                                                      @Param("studentName") String studentName);

    @Query("""
            select s from StudentEntity s
            join fetch s.classRoom c
            where s.studentCode = :studentCode
            """)
    Optional<StudentEntity> findByStudentCode(@Param("studentCode") String studentCode);

    @Query("""
            select s from StudentEntity s
            join fetch s.classRoom c
            where s.id = :id
            """)
    Optional<StudentEntity> findWithClassRoomById(@Param("id") Long id);

    @Query("""
            select s from StudentEntity s
            join fetch s.classRoom c
            where s.id in :ids
            """)
    List<StudentEntity> findWithClassRoomByIds(@Param("ids") List<Long> ids);

    @Query("""
            select s from StudentEntity s
            join fetch s.classRoom c
            where s.parentUserId = :parentUserId
            order by c.gradeName asc, c.className asc, s.studentName asc
            """)
    List<StudentEntity> findByParentUserId(@Param("parentUserId") Long parentUserId);
}

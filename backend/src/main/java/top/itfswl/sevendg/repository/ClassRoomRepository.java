package top.itfswl.sevendg.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import top.itfswl.sevendg.entity.ClassRoomEntity;

import java.util.List;
import java.util.Optional;

public interface ClassRoomRepository extends JpaRepository<ClassRoomEntity, Long> {

    Optional<ClassRoomEntity> findByClassCode(String classCode);

    @Query("""
            select c from ClassRoomEntity c
            order by c.gradeName asc, c.className asc
            """)
    List<ClassRoomEntity> findAllOrdered();
}

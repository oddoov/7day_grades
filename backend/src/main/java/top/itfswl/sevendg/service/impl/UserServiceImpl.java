package top.itfswl.sevendg.service.impl;

import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import top.itfswl.sevendg.dto.UserDtos;
import top.itfswl.sevendg.entity.ClassRoomEntity;
import top.itfswl.sevendg.entity.StudentEntity;
import top.itfswl.sevendg.entity.UserEntity;
import top.itfswl.sevendg.enums.FeaturePermission;
import top.itfswl.sevendg.enums.RoleType;
import top.itfswl.sevendg.repository.ClassRoomRepository;
import top.itfswl.sevendg.repository.StudentRepository;
import top.itfswl.sevendg.repository.UserRepository;
import top.itfswl.sevendg.service.UserService;

import java.util.Comparator;
import java.util.List;

@Service
@RequiredArgsConstructor
public class UserServiceImpl implements UserService {

    private final UserRepository userRepository;
    private final StudentRepository studentRepository;
    private final ClassRoomRepository classRoomRepository;
    private final PasswordEncoder passwordEncoder;

    @Override
    public List<UserDtos.UserResponse> listUsers(String role) {
        return userRepository.findAll().stream()
                .filter(user -> role == null || role.isBlank() || user.getRoleType().name().equalsIgnoreCase(role))
                .sorted(Comparator.comparing(UserEntity::getId))
                .map(this::toUserResponse)
                .toList();
    }

    @Override
    @Transactional
    public List<UserDtos.UserResponse> createUser(UserDtos.CreateUserRequest request) {
        String username = normalizeRequired(request.getUsername(), "用户名不能为空");
        assertUsernameAvailable(username, null);
        StudentEntity linkedStudent = loadStudent(request.getStudentId());
        ClassRoomEntity managedClassRoom = loadClassRoom(request.getManagedClassRoomId());
        RoleType roleType = request.getRoleType() == null ? RoleType.PARENT : request.getRoleType();

        UserEntity user = new UserEntity();
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(request.getPassword()));
        user.setDisplayName(normalizeRequired(request.getDisplayName(), "姓名不能为空"));
        user.setEmail(normalizeOptional(request.getEmail()));
        user.setPhone(normalizeOptional(request.getPhone()));
        user.setRoleType(roleType);
        user.setFeaturePermissions(FeaturePermission.normalizeForStorage(roleType, request.getFeaturePermissions()));
        user.setStudentId(null);
        user.setManagedClassRoomId(null);
        user.setEnabled(true);
        userRepository.save(user);

        applyBindings(user, roleType, linkedStudent, managedClassRoom);
        userRepository.save(user);

        return listUsers(null);
    }

    @Override
    @Transactional
    public List<UserDtos.UserResponse> updateUser(Long userId, UserDtos.UpdateUserRequest request) {
        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("用户不存在"));

        String username = normalizeRequired(request.getUsername(), "用户名不能为空");
        assertUsernameAvailable(username, userId);
        StudentEntity linkedStudent = loadStudent(request.getStudentId());
        ClassRoomEntity managedClassRoom = loadClassRoom(request.getManagedClassRoomId());
        RoleType roleType = request.getRoleType() == null ? user.getRoleType() : request.getRoleType();

        releaseBindings(user);

        user.setUsername(username);
        user.setDisplayName(normalizeRequired(request.getDisplayName(), "姓名不能为空"));
        user.setEmail(normalizeOptional(request.getEmail()));
        user.setPhone(normalizeOptional(request.getPhone()));
        user.setRoleType(roleType);
        if (request.getFeaturePermissions() != null) {
            user.setFeaturePermissions(FeaturePermission.normalizeForStorage(roleType, request.getFeaturePermissions()));
        }
        user.setStudentId(null);
        user.setManagedClassRoomId(null);

        String password = normalizeOptional(request.getPassword());
        if (password != null) {
            user.setPasswordHash(passwordEncoder.encode(password));
        }

        applyBindings(user, roleType, linkedStudent, managedClassRoom);
        userRepository.save(user);
        return listUsers(null);
    }

    @Override
    @Transactional
    public UserDtos.UserResponse updatePermissions(Long userId, UserDtos.UpdatePermissionsRequest request) {
        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("用户不存在"));
        user.setFeaturePermissions(FeaturePermission.normalizeForStorage(user.getRoleType(), request.getFeaturePermissions()));
        return toUserResponse(userRepository.save(user));
    }

    @Override
    @Transactional
    public List<UserDtos.UserResponse> updateUserEnabled(Long currentUserId, Long userId, UserDtos.UpdateUserEnabledRequest request) {
        if (currentUserId.equals(userId) && Boolean.FALSE.equals(request.getEnabled())) {
            throw new IllegalArgumentException("不能禁用当前登录账号");
        }

        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("用户不存在"));
        user.setEnabled(Boolean.TRUE.equals(request.getEnabled()));
        userRepository.save(user);
        return listUsers(null);
    }

    @Override
    @Transactional
    public List<UserDtos.UserResponse> deleteUser(Long currentUserId, Long userId) {
        if (currentUserId.equals(userId)) {
            throw new IllegalArgumentException("不能删除当前登录账号");
        }

        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("用户不存在"));
        releaseBindings(user);
        userRepository.delete(user);
        return listUsers(null);
    }

    @Override
    public List<UserDtos.StudentOptionResponse> listStudents(String classCode) {
        List<StudentEntity> students = classCode == null || classCode.isBlank()
                ? studentRepository.findAllWithClassRoom()
                : studentRepository.findByClassCode(classCode);
        return students.stream()
                .map(this::toStudentOption)
                .toList();
    }

    @Override
    public List<UserDtos.ClassRoomOptionResponse> listClasses() {
        return classRoomRepository.findAllOrdered().stream()
                .map(classRoom -> UserDtos.ClassRoomOptionResponse.builder()
                        .id(classRoom.getId())
                        .gradeName(classRoom.getGradeName())
                        .gradeCode(normalizeGradeCode(classRoom.getGradeCode(), classRoom.getGradeName()))
                        .classCode(classRoom.getClassCode())
                        .className(classRoom.getClassName())
                        .build())
                .toList();
    }

    @Override
    @Transactional
    public List<UserDtos.ClassRoomOptionResponse> updateClassRoom(Long currentUserId,
                                                                   Long classRoomId,
                                                                   UserDtos.UpdateClassRoomRequest request) {
        UserEntity currentUser = userRepository.findById(currentUserId)
                .orElseThrow(() -> new IllegalArgumentException("当前用户不存在"));
        if (currentUser.getRoleType() != RoleType.ADMIN) {
            throw new IllegalArgumentException("只有管理员可以管理班级所属年级");
        }

        ClassRoomEntity classRoom = classRoomRepository.findById(classRoomId)
                .orElseThrow(() -> new IllegalArgumentException("班级不存在"));
        classRoom.setGradeCode(normalizeGradeCode(request.getGradeCode(), request.getGradeName()));
        classRoom.setGradeName(normalizeRequired(request.getGradeName(), "年级名称不能为空"));
        classRoomRepository.save(classRoom);
        return listClasses();
    }

    @Override
    @Transactional
    public UserDtos.ImportStudentsResponse importStudents(UserDtos.ImportStudentsRequest request) {
        ClassRoomEntity classRoom = classRoomRepository.findByClassCode(request.getClassCode())
                .orElseGet(() -> {
                    ClassRoomEntity entity = new ClassRoomEntity();
                    entity.setClassCode(request.getClassCode());
                    entity.setClassName(request.getClassName());
                    entity.setGradeName(request.getGradeName());
                    entity.setGradeCode(normalizeGradeCode(null, request.getGradeName()));
                    return classRoomRepository.save(entity);
                });

        int imported = 0;
        List<String> rows = request.getRosterText().lines()
                .map(String::trim)
                .filter(line -> !line.isBlank())
                .toList();

        for (String row : rows) {
            String[] parts = row.split("[,，\\s]+");
            String studentCode = parts.length > 1 ? parts[0] : request.getClassCode() + "-" + String.format("%03d", imported + 1);
            String studentName = parts.length > 1 ? parts[1] : parts[0];

            StudentEntity student = studentRepository.findByStudentCode(studentCode).orElseGet(StudentEntity::new);
            student.setStudentCode(studentCode);
            student.setStudentName(studentName);
            student.setClassRoom(classRoom);
            studentRepository.save(student);
            imported++;
        }

        return UserDtos.ImportStudentsResponse.builder()
                .classCode(request.getClassCode())
                .importedCount(imported)
                .students(listStudents(request.getClassCode()))
                .build();
    }

    private UserDtos.UserResponse toUserResponse(UserEntity user) {
        StudentEntity linkedStudent = user.getStudentId() == null
                ? null
                : studentRepository.findWithClassRoomById(user.getStudentId()).orElse(null);
        ClassRoomEntity managedClassRoom = user.getManagedClassRoomId() == null
                ? null
                : classRoomRepository.findById(user.getManagedClassRoomId()).orElse(null);
        return UserDtos.UserResponse.builder()
                .id(user.getId())
                .username(user.getUsername())
                .displayName(user.getDisplayName())
                .email(user.getEmail())
                .phone(user.getPhone())
                .roleType(user.getRoleType())
                .studentId(user.getStudentId())
                .studentName(linkedStudent == null ? null : linkedStudent.getStudentName())
                .managedClassRoomId(user.getManagedClassRoomId())
                .managedClassCode(managedClassRoom == null ? null : managedClassRoom.getClassCode())
                .managedClassName(managedClassRoom == null ? null : managedClassRoom.getClassName())
                .featurePermissions(FeaturePermission.effectiveCodes(user.getRoleType(), user.getFeaturePermissions()))
                .enabled(user.isEnabled())
                .build();
    }

    private StudentEntity loadStudent(Long studentId) {
        if (studentId == null) {
            return null;
        }
        return studentRepository.findWithClassRoomById(studentId)
                .orElseThrow(() -> new IllegalArgumentException("未找到学生档案"));
    }

    private ClassRoomEntity loadClassRoom(Long classRoomId) {
        if (classRoomId == null) {
            return null;
        }
        return classRoomRepository.findById(classRoomId)
                .orElseThrow(() -> new IllegalArgumentException("未找到班级"));
    }

    private void releaseBindings(UserEntity user) {
        if (user.getRoleType() == RoleType.PARENT && user.getStudentId() != null) {
            studentRepository.findWithClassRoomById(user.getStudentId()).ifPresent(student -> {
                if (user.getId().equals(student.getParentUserId())) {
                    student.setParentUserId(null);
                    studentRepository.save(student);
                }
            });
        }

    }

    private void applyBindings(UserEntity user,
                               RoleType roleType,
                               StudentEntity linkedStudent,
                               ClassRoomEntity managedClassRoom) {
        switch (roleType) {
            case ADMIN, DIRECTOR -> {
                user.setStudentId(null);
                user.setManagedClassRoomId(null);
            }
            case TEACHER -> {
                user.setStudentId(null);
                user.setManagedClassRoomId(managedClassRoom == null ? null : managedClassRoom.getId());
            }
            case STUDENT -> {
                user.setStudentId(linkedStudent == null ? null : linkedStudent.getId());
                user.setManagedClassRoomId(null);
            }
            case PARENT -> {
                user.setStudentId(linkedStudent == null ? null : linkedStudent.getId());
                user.setManagedClassRoomId(null);
                if (linkedStudent != null) {
                    if (linkedStudent.getParentUserId() != null && !user.getId().equals(linkedStudent.getParentUserId())) {
                        throw new IllegalArgumentException("该学生已绑定其他家长账号");
                    }
                    linkedStudent.setParentUserId(user.getId());
                    studentRepository.save(linkedStudent);
                }
            }
        }
    }

    private void assertUsernameAvailable(String username, Long currentUserId) {
        userRepository.findByUsername(username)
                .filter(existing -> !existing.getId().equals(currentUserId))
                .ifPresent(existing -> {
                    throw new IllegalArgumentException("用户名已存在，请换一个");
                });
    }

    private String normalizeOptional(String value) {
        if (value == null) {
            return null;
        }
        String normalized = value.trim();
        return normalized.isEmpty() ? null : normalized;
    }

    private String normalizeRequired(String value, String message) {
        String normalized = normalizeOptional(value);
        if (normalized == null) {
            throw new IllegalArgumentException(message);
        }
        return normalized;
    }

    private String normalizeGradeCode(String gradeCode, String gradeName) {
        String normalizedCode = normalizeOptional(gradeCode);
        if (normalizedCode != null) {
            return normalizedCode.toUpperCase(java.util.Locale.ROOT);
        }
        String normalizedName = normalizeOptional(gradeName);
        if (normalizedName != null) {
            String upperName = normalizedName.toUpperCase(java.util.Locale.ROOT);
            if (upperName.contains("G1") || normalizedName.contains("高一")) {
                return "G1";
            }
            if (upperName.contains("G2") || normalizedName.contains("高二")) {
                return "G2";
            }
            if (upperName.contains("G3") || normalizedName.contains("高三")) {
                return "G3";
            }
        }
        return "G2";
    }

    private UserDtos.StudentOptionResponse toStudentOption(StudentEntity student) {
        return UserDtos.StudentOptionResponse.builder()
                .id(student.getId())
                .studentCode(student.getStudentCode())
                .studentName(student.getStudentName())
                .classCode(student.getClassRoom().getClassCode())
                .className(student.getClassRoom().getClassName())
                .parentUserId(student.getParentUserId())
                .build();
    }

}

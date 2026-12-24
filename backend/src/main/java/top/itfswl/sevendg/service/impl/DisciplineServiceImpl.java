package top.itfswl.sevendg.service.impl;

import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import top.itfswl.sevendg.dto.DisciplineDtos;
import top.itfswl.sevendg.entity.ClassRoomEntity;
import top.itfswl.sevendg.entity.DisciplineNotificationEntity;
import top.itfswl.sevendg.entity.DisciplineRecordEntity;
import top.itfswl.sevendg.entity.StudentEntity;
import top.itfswl.sevendg.entity.UserEntity;
import top.itfswl.sevendg.enums.DisciplineLevel;
import top.itfswl.sevendg.enums.RoleType;
import top.itfswl.sevendg.event.DisciplineMiniProgramNoticeEvent;
import top.itfswl.sevendg.repository.ClassRoomRepository;
import top.itfswl.sevendg.repository.DisciplineNotificationRepository;
import top.itfswl.sevendg.repository.DisciplineRecordRepository;
import top.itfswl.sevendg.repository.StudentRepository;
import top.itfswl.sevendg.repository.UserRepository;
import top.itfswl.sevendg.service.DisciplineService;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class DisciplineServiceImpl implements DisciplineService {

    private final DisciplineRecordRepository disciplineRecordRepository;
    private final DisciplineNotificationRepository disciplineNotificationRepository;
    private final UserRepository userRepository;
    private final StudentRepository studentRepository;
    private final ClassRoomRepository classRoomRepository;
    private final ApplicationEventPublisher eventPublisher;

    @Override
    public DisciplineDtos.OverviewResponse overview(Long currentUserId, String classCode, Long studentId) {
        return DisciplineDtos.OverviewResponse.builder()
                .records(records(currentUserId, classCode, studentId))
                .rankings(rankings(currentUserId, classCode))
                .notifications(notifications(currentUserId))
                .build();
    }

    @Override
    public List<DisciplineDtos.RecordResponse> records(Long currentUserId, String classCode, Long studentId) {
        UserEntity user = requiredUser(currentUserId);
        Filter filter = visibleFilter(user, normalize(classCode), studentId);
        return disciplineRecordRepository.findVisible(filter.classCode(), filter.studentId()).stream()
                .filter(record -> canSeeRecord(user, record))
                .map(this::toRecordResponse)
                .toList();
    }

    @Override
    public List<DisciplineDtos.RankingItem> rankings(Long currentUserId, String classCode) {
        UserEntity user = requiredUser(currentUserId);
        Filter filter = visibleFilter(user, normalize(classCode), null);
        List<DisciplineRecordEntity> source = filter.classCode() == null
                ? disciplineRecordRepository.findVisible(null, null)
                : disciplineRecordRepository.findByClassCode(filter.classCode());
        Map<Long, RankingAccumulator> grouped = new LinkedHashMap<>();
        for (DisciplineRecordEntity record : source) {
            if (!canSeeRecord(user, record)) {
                continue;
            }
            StudentEntity student = record.getStudent();
            grouped.computeIfAbsent(student.getId(), ignored -> new RankingAccumulator(student, record.getClassRoom()))
                    .add(record);
        }
        return grouped.values().stream()
                .map(RankingAccumulator::toResponse)
                .sorted(Comparator
                        .comparing(DisciplineDtos.RankingItem::getTotalDeductScore, Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(DisciplineDtos.RankingItem::getRecordCount, Comparator.reverseOrder())
                        .thenComparing(DisciplineDtos.RankingItem::getLatestOccurredAt, Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(DisciplineDtos.RankingItem::getStudentName, Comparator.nullsLast(String::compareTo)))
                .toList();
    }

    @Override
    @Transactional
    public DisciplineDtos.RecordResponse createRecord(Long currentUserId, DisciplineDtos.CreateRecordRequest request) {
        UserEntity user = requiredUser(currentUserId);
        if (user.getRoleType() != RoleType.ADMIN && user.getRoleType() != RoleType.DIRECTOR && user.getRoleType() != RoleType.TEACHER) {
            throw new AccessDeniedException("当前账号无权新增违纪记录");
        }
        StudentEntity student = studentRepository.findWithClassRoomById(request.getStudentId())
                .orElseThrow(() -> new IllegalArgumentException("学生不存在"));
        if (!canManageStudent(user, student)) {
            throw new AccessDeniedException("无权给该学生新增违纪记录");
        }

        DisciplineRecordEntity record = new DisciplineRecordEntity();
        record.setStudent(student);
        record.setClassRoom(student.getClassRoom());
        record.setLevel(request.getLevel() == null ? DisciplineLevel.NORMAL : request.getLevel());
        record.setContent(requiredText(request.getContent(), "请填写具体违纪内容"));
        record.setDeductScore(nonNegative(request.getDeductScore()));
        record.setRecordedByUserId(user.getId());
        record.setRecordedByName(user.getDisplayName());
        record.setOccurredAt(request.getOccurredAt() == null ? LocalDateTime.now() : request.getOccurredAt());
        disciplineRecordRepository.save(record);
        createNotifications(record, student);
        return toRecordResponse(record);
    }

    @Override
    @Transactional
    public DisciplineDtos.RecordResponse updateRecord(Long currentUserId, Long recordId, DisciplineDtos.UpdateRecordRequest request) {
        UserEntity user = requiredUser(currentUserId);
        if (user.getRoleType() != RoleType.ADMIN && user.getRoleType() != RoleType.DIRECTOR && user.getRoleType() != RoleType.TEACHER) {
            throw new AccessDeniedException("当前账号无权编辑违纪记录");
        }
        DisciplineRecordEntity record = disciplineRecordRepository.findById(recordId)
                .orElseThrow(() -> new IllegalArgumentException("违纪记录不存在"));
        if (!canManageStudent(user, record.getStudent())) {
            throw new AccessDeniedException("无权编辑该学生的违纪记录");
        }
        StudentEntity nextStudent = studentRepository.findWithClassRoomById(request.getStudentId())
                .orElseThrow(() -> new IllegalArgumentException("学生不存在"));
        if (!canManageStudent(user, nextStudent)) {
            throw new AccessDeniedException("无权把记录改到该学生名下");
        }
        boolean studentChanged = !Objects.equals(record.getStudent().getId(), nextStudent.getId());
        record.setStudent(nextStudent);
        record.setClassRoom(nextStudent.getClassRoom());
        record.setLevel(request.getLevel() == null ? DisciplineLevel.NORMAL : request.getLevel());
        record.setContent(requiredText(request.getContent(), "请填写具体违纪内容"));
        record.setDeductScore(nonNegative(request.getDeductScore()));
        record.setOccurredAt(request.getOccurredAt() == null ? record.getOccurredAt() : request.getOccurredAt());
        disciplineRecordRepository.save(record);

        if (studentChanged) {
            disciplineNotificationRepository.deleteByDisciplineRecordId(record.getId());
            createNotifications(record, nextStudent, false);
        } else {
            updateNotifications(record);
        }
        return toRecordResponse(record);
    }

    @Override
    @Transactional
    public void deleteRecord(Long currentUserId, Long recordId) {
        UserEntity user = requiredUser(currentUserId);
        if (user.getRoleType() != RoleType.ADMIN && user.getRoleType() != RoleType.DIRECTOR && user.getRoleType() != RoleType.TEACHER) {
            throw new AccessDeniedException("当前账号无权删除违纪记录");
        }
        DisciplineRecordEntity record = disciplineRecordRepository.findById(recordId)
                .orElseThrow(() -> new IllegalArgumentException("违纪记录不存在"));
        if (!canManageStudent(user, record.getStudent())) {
            throw new AccessDeniedException("无权删除该学生的违纪记录");
        }
        disciplineNotificationRepository.deleteByDisciplineRecordId(record.getId());
        disciplineRecordRepository.delete(record);
    }

    @Override
    public List<DisciplineDtos.NotificationResponse> notifications(Long currentUserId) {
        UserEntity user = requiredUser(currentUserId);
        List<DisciplineNotificationEntity> source = switch (user.getRoleType()) {
            case ADMIN, DIRECTOR -> disciplineNotificationRepository.findAllRecent();
            case TEACHER -> disciplineNotificationRepository.findByClassCode(teacherClassCode(user));
            case STUDENT, PARENT -> disciplineNotificationRepository.findByRecipientUserId(user.getId());
        };
        return source.stream()
                .filter(notification -> canSeeRecord(user, notification.getDisciplineRecord()))
                .limit(50)
                .map(this::toNotificationResponse)
                .toList();
    }

    private void createNotifications(DisciplineRecordEntity record, StudentEntity student) {
        createNotifications(record, student, true);
    }

    private void createNotifications(DisciplineRecordEntity record, StudentEntity student, boolean pushMiniProgram) {
        List<Long> recipientIds = new ArrayList<>();
        if (student.getParentUserId() != null) {
            recipientIds.add(student.getParentUserId());
        }
        userRepository.findAll().stream()
                .filter(user -> Objects.equals(user.getStudentId(), student.getId()))
                .map(UserEntity::getId)
                .forEach(recipientIds::add);

        String title = "新增违纪记录";
        String message = student.getStudentName() + " " + levelText(record.getLevel())
                + "，扣 " + scoreText(record.getDeductScore()) + " 分：" + record.getContent();
        recipientIds.stream().filter(Objects::nonNull).distinct().forEach(userId -> {
            DisciplineNotificationEntity notification = new DisciplineNotificationEntity();
            notification.setDisciplineRecord(record);
            notification.setRecipientUserId(userId);
            notification.setRecipientRole("STUDENT_OR_PARENT");
            notification.setTitle(title);
            notification.setMessage(message);
            disciplineNotificationRepository.save(notification);
            if (pushMiniProgram) {
                eventPublisher.publishEvent(new DisciplineMiniProgramNoticeEvent(userId, record.getId(), notification.getId()));
            }
        });

        DisciplineNotificationEntity classNotice = new DisciplineNotificationEntity();
        classNotice.setDisciplineRecord(record);
        classNotice.setRecipientRole("CLASS");
        classNotice.setTitle(title);
        classNotice.setMessage(message);
        disciplineNotificationRepository.save(classNotice);
    }

    private void updateNotifications(DisciplineRecordEntity record) {
        StudentEntity student = record.getStudent();
        String title = "违纪记录已更新";
        String message = student.getStudentName() + " " + levelText(record.getLevel())
                + "，扣 " + scoreText(record.getDeductScore()) + " 分：" + record.getContent();
        disciplineNotificationRepository.findByDisciplineRecordId(record.getId()).forEach(notification -> {
            notification.setTitle(title);
            notification.setMessage(message);
            disciplineNotificationRepository.save(notification);
        });
    }

    private DisciplineDtos.RecordResponse toRecordResponse(DisciplineRecordEntity record) {
        StudentEntity student = record.getStudent();
        ClassRoomEntity classRoom = record.getClassRoom();
        return DisciplineDtos.RecordResponse.builder()
                .id(record.getId())
                .studentId(student.getId())
                .studentCode(student.getStudentCode())
                .studentName(student.getStudentName())
                .classCode(classRoom.getClassCode())
                .className(classRoom.getClassName())
                .level(record.getLevel())
                .levelText(levelText(record.getLevel()))
                .content(record.getContent())
                .deductScore(record.getDeductScore())
                .recordedByUserId(record.getRecordedByUserId())
                .recordedByName(record.getRecordedByName())
                .occurredAt(record.getOccurredAt())
                .createdAt(record.getCreatedAt())
                .build();
    }

    private DisciplineDtos.NotificationResponse toNotificationResponse(DisciplineNotificationEntity notification) {
        DisciplineRecordEntity record = notification.getDisciplineRecord();
        return DisciplineDtos.NotificationResponse.builder()
                .id(notification.getId())
                .recordId(record.getId())
                .studentId(record.getStudent().getId())
                .studentName(record.getStudent().getStudentName())
                .className(record.getClassRoom().getClassName())
                .title(notification.getTitle())
                .message(notification.getMessage())
                .readAt(notification.getReadAt())
                .miniProgramStatus(notification.getMiniProgramStatus())
                .miniProgramError(notification.getMiniProgramError())
                .createdAt(notification.getCreatedAt())
                .build();
    }

    private Filter visibleFilter(UserEntity user, String requestedClassCode, Long requestedStudentId) {
        return switch (user.getRoleType()) {
            case ADMIN, DIRECTOR -> new Filter(blankToNull(requestedClassCode), requestedStudentId);
            case TEACHER -> new Filter(teacherClassCode(user), requestedStudentId);
            case STUDENT -> new Filter(null, requiredStudentId(user));
            case PARENT -> new Filter(null, requestedStudentId == null ? null : requestedStudentId);
        };
    }

    private boolean canSeeRecord(UserEntity user, DisciplineRecordEntity record) {
        return switch (user.getRoleType()) {
            case ADMIN, DIRECTOR -> true;
            case TEACHER -> record.getClassRoom() != null
                    && teacherClassCode(user).equals(record.getClassRoom().getClassCode());
            case STUDENT -> Objects.equals(user.getStudentId(), record.getStudent().getId());
            case PARENT -> Objects.equals(record.getStudent().getParentUserId(), user.getId())
                    || Objects.equals(user.getStudentId(), record.getStudent().getId());
        };
    }

    private boolean canManageStudent(UserEntity user, StudentEntity student) {
        if (user.getRoleType() == RoleType.ADMIN || user.getRoleType() == RoleType.DIRECTOR) {
            return true;
        }
        if (user.getRoleType() == RoleType.TEACHER) {
            return student.getClassRoom() != null
                    && teacherClassCode(user).equals(student.getClassRoom().getClassCode());
        }
        return false;
    }

    private String teacherClassCode(UserEntity user) {
        if (user.getManagedClassRoomId() == null) {
            throw new AccessDeniedException("当前老师账号未绑定班级");
        }
        return classRoomRepository.findById(user.getManagedClassRoomId())
                .map(ClassRoomEntity::getClassCode)
                .orElseThrow(() -> new AccessDeniedException("当前老师账号未绑定班级"));
    }

    private Long requiredStudentId(UserEntity user) {
        if (user.getStudentId() == null) {
            throw new AccessDeniedException("当前账号未绑定学生");
        }
        return user.getStudentId();
    }

    private UserEntity requiredUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("用户不存在"));
    }

    private String levelText(DisciplineLevel level) {
        return switch (level == null ? DisciplineLevel.NORMAL : level) {
            case MINOR -> "轻微违纪";
            case NORMAL -> "一般违纪";
            case SERIOUS -> "严重违纪";
            case MAJOR -> "重大违纪";
        };
    }

    private BigDecimal nonNegative(BigDecimal value) {
        if (value == null) {
            return BigDecimal.ZERO;
        }
        return value.max(BigDecimal.ZERO);
    }

    private String scoreText(BigDecimal score) {
        return score == null ? "0" : score.stripTrailingZeros().toPlainString();
    }

    private String requiredText(String value, String message) {
        String normalized = normalize(value);
        if (normalized.isBlank()) {
            throw new IllegalArgumentException(message);
        }
        return normalized;
    }

    private String normalize(String value) {
        return value == null ? "" : value.trim();
    }

    private String blankToNull(String value) {
        String normalized = normalize(value);
        return normalized.isBlank() ? null : normalized;
    }

    private record Filter(String classCode, Long studentId) {
    }

    private static class RankingAccumulator {
        private final StudentEntity student;
        private final ClassRoomEntity classRoom;
        private BigDecimal totalDeductScore = BigDecimal.ZERO;
        private long recordCount;
        private LocalDateTime latestOccurredAt;

        private RankingAccumulator(StudentEntity student, ClassRoomEntity classRoom) {
            this.student = student;
            this.classRoom = classRoom;
        }

        private void add(DisciplineRecordEntity record) {
            totalDeductScore = totalDeductScore.add(record.getDeductScore() == null ? BigDecimal.ZERO : record.getDeductScore());
            recordCount++;
            if (latestOccurredAt == null || record.getOccurredAt().isAfter(latestOccurredAt)) {
                latestOccurredAt = record.getOccurredAt();
            }
        }

        private DisciplineDtos.RankingItem toResponse() {
            return DisciplineDtos.RankingItem.builder()
                    .studentId(student.getId())
                    .studentCode(student.getStudentCode())
                    .studentName(student.getStudentName())
                    .classCode(classRoom.getClassCode())
                    .className(classRoom.getClassName())
                    .totalDeductScore(totalDeductScore)
                    .recordCount(recordCount)
                    .latestOccurredAt(latestOccurredAt)
                    .build();
        }
    }
}

package top.itfswl.sevendg.enums;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

public enum FeaturePermission {
    USER_MANAGE,
    SETTINGS,
    SCORE_SYNC,
    QUESTION_SCORES,
    GROUP_ANALYSIS,
    AI_ANALYSIS,
    AI_REVIEW,
    DISCIPLINE_MANAGE,
    GRADE_NOTIFY,
    GRADE_PUBLISH,
    GRADE_VIEW,
    DISCIPLINE_VIEW;

    public static List<String> effectiveCodes(RoleType roleType, String storedPermissions) {
        if (roleType == RoleType.ADMIN) {
            return Arrays.stream(values()).map(Enum::name).toList();
        }
        if (storedPermissions == null) {
            return defaultCodes(roleType);
        }
        Set<String> stored = parse(storedPermissions);
        return stored.stream().filter(code -> allowedFor(roleType, valueOf(code))).toList();
    }

    public static boolean allowedFor(RoleType role, FeaturePermission permission) {
        if (role == RoleType.ADMIN) return true;
        if (permission == USER_MANAGE) return false;
        return permission == GRADE_VIEW || permission == DISCIPLINE_VIEW
                || role == RoleType.DIRECTOR || role == RoleType.TEACHER;
    }

    public static String normalizeForStorage(RoleType role, List<String> permissions) {
        if (permissions == null) return null;
        for (String code : permissions) {
            String normalized = normalizeOne(code);
            if (normalized.isBlank() || !allowedFor(role, valueOf(normalized))) {
                throw new IllegalArgumentException("该角色不支持功能权限：" + code);
            }
        }
        return normalizeForStorage(permissions);
    }

    public static List<String> defaultCodes(RoleType roleType) {
        return switch (roleType) {
            case ADMIN -> Arrays.stream(values()).map(Enum::name).toList();
            case DIRECTOR -> List.of(
                    GRADE_VIEW.name(), DISCIPLINE_VIEW.name(),
                    SETTINGS.name(),
                    SCORE_SYNC.name(),
                    QUESTION_SCORES.name(),
                    GROUP_ANALYSIS.name(),
                    AI_ANALYSIS.name(),
                    AI_REVIEW.name(),
                    DISCIPLINE_MANAGE.name(),
                    GRADE_NOTIFY.name()
            );
            case TEACHER -> List.of(
                    GRADE_VIEW.name(), DISCIPLINE_VIEW.name(),
                    SETTINGS.name(),
                    SCORE_SYNC.name(),
                    QUESTION_SCORES.name(),
                    GROUP_ANALYSIS.name(),
                    AI_ANALYSIS.name(),
                    AI_REVIEW.name(),
                    DISCIPLINE_MANAGE.name(),
                    GRADE_NOTIFY.name()
            );
            case STUDENT, PARENT -> List.of(GRADE_VIEW.name(), DISCIPLINE_VIEW.name());
        };
    }

    public static boolean has(RoleType roleType, String storedPermissions, FeaturePermission permission) {
        return effectiveCodes(roleType, storedPermissions).contains(permission.name());
    }

    public static String normalizeForStorage(List<String> permissions) {
        if (permissions == null) {
            return null;
        }
        return permissions.stream()
                .map(FeaturePermission::normalizeOne)
                .filter(value -> !value.isBlank())
                .distinct()
                .collect(Collectors.joining(","));
    }

    public static Set<String> parse(String storedPermissions) {
        if (storedPermissions == null || storedPermissions.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(storedPermissions.split("[,，\\s]+"))
                .map(FeaturePermission::normalizeOne)
                .filter(value -> !value.isBlank())
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private static String normalizeOne(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        String normalized = value.trim().toUpperCase();
        try {
            return FeaturePermission.valueOf(normalized).name();
        } catch (Exception ex) {
            return "";
        }
    }
}

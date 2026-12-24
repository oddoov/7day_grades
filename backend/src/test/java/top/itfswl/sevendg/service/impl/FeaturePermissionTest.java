package top.itfswl.sevendg.service.impl;

import org.junit.jupiter.api.Test;
import top.itfswl.sevendg.enums.FeaturePermission;
import top.itfswl.sevendg.enums.RoleType;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class FeaturePermissionTest {
    @Test void publishingRequiresExplicitAuthorization() {
        for (RoleType role : RoleType.values()) {
            assertEquals(role == RoleType.ADMIN, FeaturePermission.has(role, null, FeaturePermission.GRADE_PUBLISH));
        }
        assertTrue(FeaturePermission.has(RoleType.TEACHER, "GRADE_PUBLISH", FeaturePermission.GRADE_PUBLISH));
        assertFalse(FeaturePermission.has(RoleType.TEACHER, "", FeaturePermission.GRADE_PUBLISH));
    }
    @Test void studentCannotAcquireStaffPowersThroughStalePermissions() {
        assertEquals(List.of("GRADE_VIEW"), FeaturePermission.effectiveCodes(RoleType.STUDENT, "SETTINGS,GRADE_PUBLISH,GRADE_VIEW"));
        assertThrows(IllegalArgumentException.class, () -> FeaturePermission.normalizeForStorage(RoleType.PARENT, List.of("GRADE_PUBLISH")));
        assertThrows(IllegalArgumentException.class, () -> FeaturePermission.normalizeForStorage(RoleType.DIRECTOR, List.of("USER_MANAGE")));
    }
    @Test void explicitEmptyGrantsAndDefaultGrantsAreDifferent() {
        assertTrue(FeaturePermission.has(RoleType.PARENT, null, FeaturePermission.GRADE_VIEW));
        assertFalse(FeaturePermission.has(RoleType.PARENT, "", FeaturePermission.GRADE_VIEW));
        assertTrue(FeaturePermission.has(RoleType.ADMIN, "", FeaturePermission.GRADE_PUBLISH));
        assertThrows(IllegalArgumentException.class, () -> FeaturePermission.normalizeForStorage(RoleType.TEACHER, List.of("TYPO")));
    }
}

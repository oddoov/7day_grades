package top.itfswl.sevendg.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import top.itfswl.sevendg.dto.UserDtos;
import top.itfswl.sevendg.security.AuthenticatedUser;
import top.itfswl.sevendg.service.UserService;

import java.util.List;

@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    @GetMapping
    public List<UserDtos.UserResponse> listUsers(@RequestParam(required = false) String role) {
        return userService.listUsers(role);
    }

    @PostMapping
    public List<UserDtos.UserResponse> createUser(@Valid @RequestBody UserDtos.CreateUserRequest request) {
        return userService.createUser(request);
    }

    @PutMapping("/{userId}")
    public List<UserDtos.UserResponse> updateUser(@PathVariable Long userId,
                                                  @Valid @RequestBody UserDtos.UpdateUserRequest request) {
        return userService.updateUser(userId, request);
    }

    @PutMapping("/{userId}/permissions")
    public UserDtos.UserResponse updatePermissions(@PathVariable Long userId,
            @Valid @RequestBody UserDtos.UpdatePermissionsRequest request) {
        return userService.updatePermissions(userId, request);
    }

    @PatchMapping("/{userId}/enabled")
    public List<UserDtos.UserResponse> updateUserEnabled(@AuthenticationPrincipal AuthenticatedUser authenticatedUser,
                                                         @PathVariable Long userId,
                                                         @Valid @RequestBody UserDtos.UpdateUserEnabledRequest request) {
        return userService.updateUserEnabled(authenticatedUser.getId(), userId, request);
    }

    @DeleteMapping("/{userId}")
    public List<UserDtos.UserResponse> deleteUser(@AuthenticationPrincipal AuthenticatedUser authenticatedUser,
                                                  @PathVariable Long userId) {
        return userService.deleteUser(authenticatedUser.getId(), userId);
    }

    @GetMapping("/students")
    public List<UserDtos.StudentOptionResponse> listStudents(@RequestParam(required = false) String classCode) {
        return userService.listStudents(classCode);
    }

    @GetMapping("/classes")
    public List<UserDtos.ClassRoomOptionResponse> listClasses() {
        return userService.listClasses();
    }

    @PutMapping("/classes/{classRoomId}")
    public List<UserDtos.ClassRoomOptionResponse> updateClassRoom(@AuthenticationPrincipal AuthenticatedUser authenticatedUser,
                                                                   @PathVariable Long classRoomId,
                                                                   @Valid @RequestBody UserDtos.UpdateClassRoomRequest request) {
        return userService.updateClassRoom(authenticatedUser.getId(), classRoomId, request);
    }

    @PostMapping("/students/import")
    public UserDtos.ImportStudentsResponse importStudents(@Valid @RequestBody UserDtos.ImportStudentsRequest request) {
        return userService.importStudents(request);
    }
}

package top.itfswl.sevendg.service;

import top.itfswl.sevendg.dto.UserDtos;

import java.util.List;

public interface UserService {
    UserDtos.UserResponse updatePermissions(Long userId, UserDtos.UpdatePermissionsRequest request);

    List<UserDtos.UserResponse> listUsers(String role);

    List<UserDtos.UserResponse> createUser(UserDtos.CreateUserRequest request);

    List<UserDtos.UserResponse> updateUser(Long userId, UserDtos.UpdateUserRequest request);

    List<UserDtos.UserResponse> updateUserEnabled(Long currentUserId, Long userId, UserDtos.UpdateUserEnabledRequest request);

    List<UserDtos.UserResponse> deleteUser(Long currentUserId, Long userId);

    List<UserDtos.StudentOptionResponse> listStudents(String classCode);

    List<UserDtos.ClassRoomOptionResponse> listClasses();

    List<UserDtos.ClassRoomOptionResponse> updateClassRoom(Long currentUserId,
                                                           Long classRoomId,
                                                           UserDtos.UpdateClassRoomRequest request);

    UserDtos.ImportStudentsResponse importStudents(UserDtos.ImportStudentsRequest request);
}

package com.example.usersapi.service;

import com.example.usersapi.exception.ConflictException;
import com.example.usersapi.exception.ForbiddenException;
import com.example.usersapi.model.CreateUserRequest;
import com.example.usersapi.model.UpdateUserRequest;
import com.example.usersapi.model.User;
import com.example.usersapi.repository.UserRepository;
import java.util.List;

public class UserServiceImpl implements UserService {

    private final UserRepository userRepository;

    public UserServiceImpl(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    public User createUser(CreateUserRequest request) {
        return userRepository.createUser(request);
    }

    @Override
    public User getUserById(String userId) {
        return userRepository.findById(userId);
    }

    @Override
    public User updateUser(String userId, UpdateUserRequest request, String callerSub, List<String> callerGroups) {
        assertOwnerOrAdmin(userId, callerSub, callerGroups);
        User currentUser = userRepository.findById(userId);
        if (request.getEmail() != null && !request.getEmail().equals(currentUser.getEmail())) {
            if (userRepository.existsByEmail(request.getEmail())) {
                throw new ConflictException("A user with this email address already exists.");
            }
        }
        userRepository.updateUser(userId, request);
        return userRepository.findById(userId);
    }

    @Override
    public void deleteUser(String userId, String callerSub, List<String> callerGroups) {
        assertOwnerOrAdmin(userId, callerSub, callerGroups);
        userRepository.findById(userId);
        userRepository.deleteUser(userId);
    }

    private void assertOwnerOrAdmin(String userId, String callerSub, List<String> callerGroups) {
        if (!userId.equals(callerSub) && !callerGroups.contains("admin")) {
            throw new ForbiddenException("You do not have permission to perform this action on the requested resource.");
        }
    }
}

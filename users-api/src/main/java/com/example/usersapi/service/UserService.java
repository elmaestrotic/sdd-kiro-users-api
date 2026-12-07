package com.example.usersapi.service;

import com.example.usersapi.model.CreateUserRequest;
import com.example.usersapi.model.UpdateUserRequest;
import com.example.usersapi.model.User;
import java.util.List;

public interface UserService {

    User createUser(CreateUserRequest request);

    User getUserById(String userId);

    User updateUser(String userId, UpdateUserRequest request, String callerSub, List<String> callerGroups);

    void deleteUser(String userId, String callerSub, List<String> callerGroups);
}

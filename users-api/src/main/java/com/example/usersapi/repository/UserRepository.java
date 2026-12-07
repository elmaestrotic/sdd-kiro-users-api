package com.example.usersapi.repository;

import com.example.usersapi.model.CreateUserRequest;
import com.example.usersapi.model.UpdateUserRequest;
import com.example.usersapi.model.User;

public interface UserRepository {

    User createUser(CreateUserRequest request);

    User findById(String userId);

    boolean existsByEmail(String email);

    void updateUser(String userId, UpdateUserRequest request);

    void deleteUser(String userId);
}

package com.example.usersapi.service;

import com.example.usersapi.exception.ConflictException;
import com.example.usersapi.exception.ForbiddenException;
import com.example.usersapi.exception.NotFoundException;
import com.example.usersapi.model.CreateUserRequest;
import com.example.usersapi.model.UpdateUserRequest;
import com.example.usersapi.model.User;
import com.example.usersapi.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserServiceImplTest {

    static final String OWNER_ID   = "user-123";
    static final String ADMIN_SUB  = "admin-456";
    static final List<String> ADMIN_GROUPS = List.of("admin");
    static final List<String> NO_GROUPS    = Collections.emptyList();

    @Mock
    UserRepository userRepository;

    @InjectMocks
    UserServiceImpl userService;

    // -------------------------------------------------------------------------
    // createUser
    // -------------------------------------------------------------------------

    @Test
    void createUser_happyPath_returnsUserFromRepository() {
        CreateUserRequest request = new CreateUserRequest();
        request.setEmail("alice@example.com");

        User expected = new User();
        expected.setId("new-id");

        when(userRepository.createUser(request)).thenReturn(expected);

        User result = userService.createUser(request);

        assertSame(expected, result);
        verify(userRepository).createUser(request);
    }

    @Test
    void createUser_repositoryThrowsConflictException_propagates() {
        CreateUserRequest request = new CreateUserRequest();
        request.setEmail("dup@example.com");

        when(userRepository.createUser(request))
                .thenThrow(new ConflictException("Email already in use."));

        assertThrows(ConflictException.class, () -> userService.createUser(request));
    }

    // -------------------------------------------------------------------------
    // getUserById
    // -------------------------------------------------------------------------

    @Test
    void getUserById_happyPath_returnsUserFromRepository() {
        User expected = new User();
        expected.setId(OWNER_ID);

        when(userRepository.findById(OWNER_ID)).thenReturn(expected);

        User result = userService.getUserById(OWNER_ID);

        assertSame(expected, result);
        verify(userRepository).findById(OWNER_ID);
    }

    @Test
    void getUserById_repositoryThrowsNotFoundException_propagates() {
        when(userRepository.findById("missing"))
                .thenThrow(new NotFoundException("User not found."));

        assertThrows(NotFoundException.class, () -> userService.getUserById("missing"));
    }

    // -------------------------------------------------------------------------
    // updateUser
    // -------------------------------------------------------------------------

    @Test
    void updateUser_callerIsOwner_succeeds() {
        UpdateUserRequest request = new UpdateUserRequest();
        request.setFirstName("Alice");

        User current = new User();
        current.setId(OWNER_ID);
        current.setEmail("alice@example.com");

        User updated = new User();
        updated.setId(OWNER_ID);
        updated.setFirstName("Alice");

        when(userRepository.findById(OWNER_ID)).thenReturn(current, updated);

        User result = userService.updateUser(OWNER_ID, request, OWNER_ID, NO_GROUPS);

        assertSame(updated, result);
        verify(userRepository).updateUser(OWNER_ID, request);
    }

    @Test
    void updateUser_callerIsAdmin_succeeds() {
        UpdateUserRequest request = new UpdateUserRequest();
        request.setFirstName("Bob");

        User current = new User();
        current.setId(OWNER_ID);
        current.setEmail("bob@example.com");

        User updated = new User();
        updated.setId(OWNER_ID);
        updated.setFirstName("Bob");

        when(userRepository.findById(OWNER_ID)).thenReturn(current, updated);

        User result = userService.updateUser(OWNER_ID, request, ADMIN_SUB, ADMIN_GROUPS);

        assertSame(updated, result);
        verify(userRepository).updateUser(OWNER_ID, request);
    }

    @Test
    void updateUser_callerIsNeitherOwnerNorAdmin_throwsForbiddenException() {
        UpdateUserRequest request = new UpdateUserRequest();

        assertThrows(ForbiddenException.class,
                () -> userService.updateUser(OWNER_ID, request, "other", NO_GROUPS));

        verify(userRepository, never()).findById(any());
    }

    @Test
    void updateUser_userNotFound_notFoundExceptionPropagates() {
        UpdateUserRequest request = new UpdateUserRequest();
        request.setEmail("newemail@example.com");

        when(userRepository.findById(OWNER_ID))
                .thenThrow(new NotFoundException("User not found."));

        assertThrows(NotFoundException.class,
                () -> userService.updateUser(OWNER_ID, request, OWNER_ID, NO_GROUPS));
    }

    @Test
    void updateUser_newEmailAlreadyTaken_throwsConflictException() {
        UpdateUserRequest request = new UpdateUserRequest();
        request.setEmail("taken@example.com");

        User current = new User();
        current.setEmail("original@example.com");

        when(userRepository.findById(OWNER_ID)).thenReturn(current);
        when(userRepository.existsByEmail("taken@example.com")).thenReturn(true);

        assertThrows(ConflictException.class,
                () -> userService.updateUser(OWNER_ID, request, OWNER_ID, NO_GROUPS));

        verify(userRepository, never()).updateUser(any(), any());
    }

    @Test
    void updateUser_emailUnchanged_existsByEmailIsNeverCalled() {
        UpdateUserRequest request = new UpdateUserRequest();
        request.setEmail("same@example.com");

        User current = new User();
        current.setEmail("same@example.com");

        User updated = new User();
        updated.setEmail("same@example.com");

        when(userRepository.findById(OWNER_ID)).thenReturn(current, updated);

        userService.updateUser(OWNER_ID, request, OWNER_ID, NO_GROUPS);

        verify(userRepository, never()).existsByEmail(any());
        verify(userRepository).updateUser(OWNER_ID, request);
    }

    // -------------------------------------------------------------------------
    // deleteUser
    // -------------------------------------------------------------------------

    @Test
    void deleteUser_callerIsOwner_succeeds() {
        User user = new User();
        user.setId(OWNER_ID);

        when(userRepository.findById(OWNER_ID)).thenReturn(user);

        userService.deleteUser(OWNER_ID, OWNER_ID, NO_GROUPS);

        verify(userRepository).deleteUser(OWNER_ID);
    }

    @Test
    void deleteUser_callerIsAdmin_succeeds() {
        User user = new User();
        user.setId(OWNER_ID);

        when(userRepository.findById(OWNER_ID)).thenReturn(user);

        userService.deleteUser(OWNER_ID, ADMIN_SUB, ADMIN_GROUPS);

        verify(userRepository).deleteUser(OWNER_ID);
    }

    @Test
    void deleteUser_callerIsNeitherOwnerNorAdmin_throwsForbiddenException() {
        assertThrows(ForbiddenException.class,
                () -> userService.deleteUser(OWNER_ID, "other", NO_GROUPS));

        verify(userRepository, never()).findById(any());
    }

    @Test
    void deleteUser_userNotFound_notFoundExceptionPropagates() {
        when(userRepository.findById(OWNER_ID))
                .thenThrow(new NotFoundException("User not found."));

        assertThrows(NotFoundException.class,
                () -> userService.deleteUser(OWNER_ID, OWNER_ID, NO_GROUPS));
    }
}

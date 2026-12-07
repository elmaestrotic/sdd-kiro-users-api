package com.example.usersapi.repository;

import com.example.usersapi.exception.ConflictException;
import com.example.usersapi.exception.NotFoundException;
import com.example.usersapi.model.CreateUserRequest;
import com.example.usersapi.model.UpdateUserRequest;
import com.example.usersapi.model.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import software.amazon.awssdk.services.cognitoidentityprovider.CognitoIdentityProviderClient;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AdminCreateUserRequest;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AdminCreateUserResponse;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AdminDeleteUserRequest;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AdminDeleteUserResponse;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AdminGetUserRequest;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AdminGetUserResponse;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AdminSetUserPasswordRequest;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AdminSetUserPasswordResponse;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AdminUpdateUserAttributesRequest;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AdminUpdateUserAttributesResponse;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AliasExistsException;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AttributeType;
import software.amazon.awssdk.services.cognitoidentityprovider.model.ListUsersRequest;
import software.amazon.awssdk.services.cognitoidentityprovider.model.ListUsersResponse;
import software.amazon.awssdk.services.cognitoidentityprovider.model.UserNotFoundException;
import software.amazon.awssdk.services.cognitoidentityprovider.model.UserType;
import software.amazon.awssdk.services.cognitoidentityprovider.model.UsernameExistsException;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CognitoUserRepositoryTest {

    private static final String TEST_POOL_ID = "us-east-1_testPool";
    private static final String TEST_SUB    = "550e8400-e29b-41d4-a716-446655440000";
    private static final String TEST_EMAIL  = "jane.doe@example.com";
    private static final String TEST_FIRST  = "Jane";
    private static final String TEST_LAST   = "Doe";

    @Mock
    private CognitoIdentityProviderClient cognitoClient;

    private CognitoUserRepository repository;

    @BeforeEach
    void setUp() {
        repository = new CognitoUserRepository(cognitoClient, TEST_POOL_ID);
    }

    // ─────────────────────────────────────────────
    // createUser — happy path
    // ─────────────────────────────────────────────

    @Test
    void createUser_happyPath_returnsMappedUser() {
        // Stub adminCreateUser → returns user with sub attribute
        AdminCreateUserResponse createResponse = AdminCreateUserResponse.builder()
                .user(UserType.builder()
                        .attributes(AttributeType.builder().name("sub").value(TEST_SUB).build())
                        .build())
                .build();
        when(cognitoClient.adminCreateUser(any(AdminCreateUserRequest.class))).thenReturn(createResponse);

        // Stub adminSetUserPassword
        when(cognitoClient.adminSetUserPassword(any(AdminSetUserPasswordRequest.class)))
                .thenReturn(AdminSetUserPasswordResponse.builder().build());

        // Stub adminGetUser (called by findById inside createUser)
        AdminGetUserResponse getResponse = buildGetUserResponse();
        when(cognitoClient.adminGetUser(any(AdminGetUserRequest.class))).thenReturn(getResponse);

        CreateUserRequest req = buildCreateRequest();
        User result = repository.createUser(req);

        // Verify adminCreateUser used email as username
        ArgumentCaptor<AdminCreateUserRequest> createCaptor = ArgumentCaptor.forClass(AdminCreateUserRequest.class);
        verify(cognitoClient).adminCreateUser(createCaptor.capture());
        assertEquals(TEST_EMAIL, createCaptor.getValue().username());

        // Verify adminSetUserPassword used sub as username and permanent=true
        ArgumentCaptor<AdminSetUserPasswordRequest> pwCaptor = ArgumentCaptor.forClass(AdminSetUserPasswordRequest.class);
        verify(cognitoClient).adminSetUserPassword(pwCaptor.capture());
        assertEquals(TEST_SUB, pwCaptor.getValue().username());
        assertTrue(pwCaptor.getValue().permanent());

        // Verify returned user has correct id
        assertEquals(TEST_SUB, result.getId());
        assertEquals(TEST_FIRST, result.getFirstName());
        assertEquals(TEST_LAST, result.getLastName());
        assertEquals(TEST_EMAIL, result.getEmail());
    }

    @Test
    void createUser_usernameExistsException_throwsConflictException() {
        when(cognitoClient.adminCreateUser(any(AdminCreateUserRequest.class)))
                .thenThrow(UsernameExistsException.builder().message("exists").build());

        assertThrows(ConflictException.class, () -> repository.createUser(buildCreateRequest()));
    }

    @Test
    void createUser_aliasExistsException_throwsConflictException() {
        when(cognitoClient.adminCreateUser(any(AdminCreateUserRequest.class)))
                .thenThrow(AliasExistsException.builder().message("alias exists").build());

        assertThrows(ConflictException.class, () -> repository.createUser(buildCreateRequest()));
    }

    // ─────────────────────────────────────────────
    // findById
    // ─────────────────────────────────────────────

    @Test
    void findById_happyPath_mapsAllAttributes() {
        when(cognitoClient.adminGetUser(any(AdminGetUserRequest.class))).thenReturn(buildGetUserResponse());

        User user = repository.findById(TEST_SUB);

        assertEquals(TEST_SUB,   user.getId());
        assertEquals(TEST_FIRST, user.getFirstName());
        assertEquals(TEST_LAST,  user.getLastName());
        assertEquals(TEST_EMAIL, user.getEmail());
        assertNotNull(user.getCreatedAt());
        // ISO 8601 offset format expected (e.g. "2024-01-15T10:30:00Z")
        assertTrue(user.getCreatedAt().contains("T"), "createdAt should be ISO 8601 formatted");
    }

    @Test
    void findById_userNotFound_throwsNotFoundException() {
        when(cognitoClient.adminGetUser(any(AdminGetUserRequest.class)))
                .thenThrow(UserNotFoundException.builder().message("not found").build());

        assertThrows(NotFoundException.class, () -> repository.findById(TEST_SUB));
    }

    // ─────────────────────────────────────────────
    // existsByEmail
    // ─────────────────────────────────────────────

    @Test
    void existsByEmail_oneUserFound_returnsTrue() {
        ListUsersResponse response = ListUsersResponse.builder()
                .users(UserType.builder().build())
                .build();
        when(cognitoClient.listUsers(any(ListUsersRequest.class))).thenReturn(response);

        assertTrue(repository.existsByEmail(TEST_EMAIL));
    }

    @Test
    void existsByEmail_noUsersFound_returnsFalse() {
        ListUsersResponse response = ListUsersResponse.builder()
                .users(List.of())
                .build();
        when(cognitoClient.listUsers(any(ListUsersRequest.class))).thenReturn(response);

        assertFalse(repository.existsByEmail(TEST_EMAIL));
    }

    // ─────────────────────────────────────────────
    // updateUser
    // ─────────────────────────────────────────────

    @Test
    void updateUser_firstNameOnly_sendsOneAttribute() {
        when(cognitoClient.adminUpdateUserAttributes(any(AdminUpdateUserAttributesRequest.class)))
                .thenReturn(AdminUpdateUserAttributesResponse.builder().build());

        UpdateUserRequest req = new UpdateUserRequest();
        req.setFirstName("NewFirst");

        repository.updateUser(TEST_SUB, req);

        ArgumentCaptor<AdminUpdateUserAttributesRequest> captor =
                ArgumentCaptor.forClass(AdminUpdateUserAttributesRequest.class);
        verify(cognitoClient).adminUpdateUserAttributes(captor.capture());

        List<AttributeType> attrs = captor.getValue().userAttributes();
        assertEquals(1, attrs.size());
        assertEquals("custom:firstName", attrs.get(0).name());
        assertEquals("NewFirst", attrs.get(0).value());
    }

    @Test
    void updateUser_allThreeFields_sendsThreeAttributes() {
        when(cognitoClient.adminUpdateUserAttributes(any(AdminUpdateUserAttributesRequest.class)))
                .thenReturn(AdminUpdateUserAttributesResponse.builder().build());

        UpdateUserRequest req = new UpdateUserRequest();
        req.setFirstName("NewFirst");
        req.setLastName("NewLast");
        req.setEmail("new@example.com");

        repository.updateUser(TEST_SUB, req);

        ArgumentCaptor<AdminUpdateUserAttributesRequest> captor =
                ArgumentCaptor.forClass(AdminUpdateUserAttributesRequest.class);
        verify(cognitoClient).adminUpdateUserAttributes(captor.capture());

        assertEquals(3, captor.getValue().userAttributes().size());
    }

    @Test
    void updateUser_userNotFound_throwsNotFoundException() {
        when(cognitoClient.adminUpdateUserAttributes(any(AdminUpdateUserAttributesRequest.class)))
                .thenThrow(UserNotFoundException.builder().message("not found").build());

        UpdateUserRequest req = new UpdateUserRequest();
        req.setFirstName("X");

        assertThrows(NotFoundException.class, () -> repository.updateUser(TEST_SUB, req));
    }

    // ─────────────────────────────────────────────
    // deleteUser
    // ─────────────────────────────────────────────

    @Test
    void deleteUser_happyPath_callsAdminDeleteUserWithCorrectUsername() {
        // adminDeleteUser no es void: devuelve AdminDeleteUserResponse (vacio)
        when(cognitoClient.adminDeleteUser(any(AdminDeleteUserRequest.class)))
                .thenReturn(AdminDeleteUserResponse.builder().build());

        repository.deleteUser(TEST_SUB);

        ArgumentCaptor<AdminDeleteUserRequest> captor = ArgumentCaptor.forClass(AdminDeleteUserRequest.class);
        verify(cognitoClient).adminDeleteUser(captor.capture());
        assertEquals(TEST_SUB, captor.getValue().username());
        assertEquals(TEST_POOL_ID, captor.getValue().userPoolId());
    }

    @Test
    void deleteUser_userNotFound_throwsNotFoundException() {
        doThrow(UserNotFoundException.builder().message("not found").build())
                .when(cognitoClient).adminDeleteUser(any(AdminDeleteUserRequest.class));

        assertThrows(NotFoundException.class, () -> repository.deleteUser(TEST_SUB));
    }

    // ─────────────────────────────────────────────
    // Helpers
    // ─────────────────────────────────────────────

    private CreateUserRequest buildCreateRequest() {
        CreateUserRequest req = new CreateUserRequest();
        req.setEmail(TEST_EMAIL);
        req.setFirstName(TEST_FIRST);
        req.setLastName(TEST_LAST);
        req.setPassword("Test@1234");
        return req;
    }

    private AdminGetUserResponse buildGetUserResponse() {
        return AdminGetUserResponse.builder()
                .userAttributes(
                        AttributeType.builder().name("sub").value(TEST_SUB).build(),
                        AttributeType.builder().name("email").value(TEST_EMAIL).build(),
                        AttributeType.builder().name("custom:firstName").value(TEST_FIRST).build(),
                        AttributeType.builder().name("custom:lastName").value(TEST_LAST).build()
                )
                .userCreateDate(Instant.parse("2024-01-15T10:30:00Z"))
                .build();
    }
}

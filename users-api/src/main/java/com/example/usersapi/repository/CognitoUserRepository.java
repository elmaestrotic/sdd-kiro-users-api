package com.example.usersapi.repository;

import com.example.usersapi.exception.ConflictException;
import com.example.usersapi.exception.NotFoundException;
import com.example.usersapi.model.CreateUserRequest;
import com.example.usersapi.model.UpdateUserRequest;
import com.example.usersapi.model.User;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import software.amazon.awssdk.services.cognitoidentityprovider.CognitoIdentityProviderClient;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AdminCreateUserRequest;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AdminCreateUserResponse;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AdminDeleteUserRequest;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AdminGetUserRequest;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AdminGetUserResponse;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AdminSetUserPasswordRequest;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AdminUpdateUserAttributesRequest;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AliasExistsException;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AttributeType;
import software.amazon.awssdk.services.cognitoidentityprovider.model.CognitoIdentityProviderException;
import software.amazon.awssdk.services.cognitoidentityprovider.model.DeliveryMediumType;
import software.amazon.awssdk.services.cognitoidentityprovider.model.ListUsersRequest;
import software.amazon.awssdk.services.cognitoidentityprovider.model.ListUsersResponse;
import software.amazon.awssdk.services.cognitoidentityprovider.model.MessageActionType;
import software.amazon.awssdk.services.cognitoidentityprovider.model.UserNotFoundException;
import software.amazon.awssdk.services.cognitoidentityprovider.model.UserType;
import software.amazon.awssdk.services.cognitoidentityprovider.model.UsernameExistsException;

import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

public class CognitoUserRepository implements UserRepository {

    private static final Logger logger = LoggerFactory.getLogger(CognitoUserRepository.class);

    private final CognitoIdentityProviderClient cognitoClient;
    private final String userPoolId;

    public CognitoUserRepository(CognitoIdentityProviderClient cognitoClient) {
        this.cognitoClient = cognitoClient;
        this.userPoolId = System.getenv("COGNITO_USER_POOL_ID");
    }

    // Package-private constructor for unit tests
    CognitoUserRepository(CognitoIdentityProviderClient cognitoClient, String userPoolId) {
        this.cognitoClient = cognitoClient;
        this.userPoolId = userPoolId;
    }

    @Override
    public User createUser(CreateUserRequest request) {
        try {
            List<AttributeType> attributes = new ArrayList<>();
            attributes.add(AttributeType.builder().name("email").value(request.getEmail()).build());
            attributes.add(AttributeType.builder().name("custom:firstName").value(request.getFirstName()).build());
            attributes.add(AttributeType.builder().name("custom:lastName").value(request.getLastName()).build());

            AdminCreateUserRequest createRequest = AdminCreateUserRequest.builder()
                    .userPoolId(userPoolId)
                    .username(request.getEmail())
                    .userAttributes(attributes)
                    .messageAction(MessageActionType.SUPPRESS)
                    .build();

            AdminCreateUserResponse createResponse = cognitoClient.adminCreateUser(createRequest);

            String sub = createResponse.user().attributes().stream()
                    .filter(attr -> "sub".equals(attr.name()))
                    .findFirst()
                    .map(AttributeType::value)
                    .orElseThrow(() -> new RuntimeException("Cognito did not return a sub for the created user"));

            AdminSetUserPasswordRequest setPasswordRequest = AdminSetUserPasswordRequest.builder()
                    .userPoolId(userPoolId)
                    .username(sub)
                    .password(request.getPassword())
                    .permanent(true)
                    .build();

            cognitoClient.adminSetUserPassword(setPasswordRequest);

            return findById(sub);

        } catch (UsernameExistsException e) {
            throw new ConflictException("A user with this email address already exists.");
        } catch (AliasExistsException e) {
            throw new ConflictException("A user with this email address already exists.");
        } catch (ConflictException | NotFoundException e) {
            throw e;
        } catch (CognitoIdentityProviderException e) {
            logger.error("Unexpected Cognito error during createUser", e);
            throw new RuntimeException("Unexpected Cognito error", e);
        }
    }

    @Override
    public User findById(String userId) {
        try {
            AdminGetUserRequest getRequest = AdminGetUserRequest.builder()
                    .userPoolId(userPoolId)
                    .username(userId)
                    .build();

            AdminGetUserResponse response = cognitoClient.adminGetUser(getRequest);

            User user = new User();
            for (AttributeType attr : response.userAttributes()) {
                switch (attr.name()) {
                    case "sub":
                        user.setId(attr.value());
                        break;
                    case "custom:firstName":
                        user.setFirstName(attr.value());
                        break;
                    case "custom:lastName":
                        user.setLastName(attr.value());
                        break;
                    case "email":
                        user.setEmail(attr.value());
                        break;
                    default:
                        break;
                }
            }

            String createdAt = DateTimeFormatter.ISO_OFFSET_DATE_TIME
                    .withZone(ZoneOffset.UTC)
                    .format(response.userCreateDate());
            user.setCreatedAt(createdAt);

            return user;

        } catch (UserNotFoundException e) {
            throw new NotFoundException("No user found with the provided ID.");
        } catch (CognitoIdentityProviderException e) {
            logger.error("Unexpected Cognito error during findById", e);
            throw new RuntimeException("Unexpected Cognito error", e);
        }
    }

    @Override
    public boolean existsByEmail(String email) {
        try {
            ListUsersRequest listRequest = ListUsersRequest.builder()
                    .userPoolId(userPoolId)
                    .filter("email = \"" + email + "\"")
                    .build();

            ListUsersResponse response = cognitoClient.listUsers(listRequest);
            return !response.users().isEmpty();

        } catch (CognitoIdentityProviderException e) {
            logger.error("Unexpected Cognito error during existsByEmail", e);
            throw new RuntimeException("Unexpected Cognito error", e);
        }
    }

    @Override
    public void updateUser(String userId, UpdateUserRequest request) {
        try {
            List<AttributeType> attributes = new ArrayList<>();
            if (request.getEmail() != null) {
                attributes.add(AttributeType.builder().name("email").value(request.getEmail()).build());
            }
            if (request.getFirstName() != null) {
                attributes.add(AttributeType.builder().name("custom:firstName").value(request.getFirstName()).build());
            }
            if (request.getLastName() != null) {
                attributes.add(AttributeType.builder().name("custom:lastName").value(request.getLastName()).build());
            }

            AdminUpdateUserAttributesRequest updateRequest = AdminUpdateUserAttributesRequest.builder()
                    .userPoolId(userPoolId)
                    .username(userId)
                    .userAttributes(attributes)
                    .build();

            cognitoClient.adminUpdateUserAttributes(updateRequest);

        } catch (UserNotFoundException e) {
            throw new NotFoundException("No user found with the provided ID.");
        } catch (CognitoIdentityProviderException e) {
            logger.error("Unexpected Cognito error during updateUser", e);
            throw new RuntimeException("Unexpected Cognito error", e);
        }
    }

    @Override
    public void deleteUser(String userId) {
        try {
            AdminDeleteUserRequest deleteRequest = AdminDeleteUserRequest.builder()
                    .userPoolId(userPoolId)
                    .username(userId)
                    .build();

            cognitoClient.adminDeleteUser(deleteRequest);

        } catch (UserNotFoundException e) {
            throw new NotFoundException("No user found with the provided ID.");
        } catch (CognitoIdentityProviderException e) {
            logger.error("Unexpected Cognito error during deleteUser", e);
            throw new RuntimeException("Unexpected Cognito error", e);
        }
    }
}

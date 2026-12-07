package com.example.usersapi.handler;

import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPResponse;
import com.example.usersapi.exception.ConflictException;
import com.example.usersapi.exception.ForbiddenException;
import com.example.usersapi.exception.NotFoundException;
import com.example.usersapi.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.example.usersapi.handler.EventFixtures.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class UpdateUserHandlerTest {

    private static final String BODY = "{\"firstName\":\"Augusta\"}";

    private UserService userService;
    private UpdateUserHandler handler;

    @BeforeEach
    void setUp() {
        userService = mock(UserService.class);
        handler = new UpdateUserHandler(userService);
    }

    @Test
    void returns200WhenOwnerUpdates() throws Exception {
        when(userService.updateUser(eq(OWNER_ID), any(), eq(OWNER_ID), eq(List.of())))
                .thenReturn(user(OWNER_ID));

        APIGatewayV2HTTPResponse response =
                handler.handleRequest(event(BODY, OWNER_ID, claims(OWNER_ID, null)), null);

        assertEquals(200, response.getStatusCode());
        assertEquals(OWNER_ID, body(response).get("id"));
    }

    @Test
    void passesAdminGroupWhenClaimUsesApiGatewayFormat() {
        // API Gateway HTTP API suele entregar los arreglos así: "[admin]"
        when(userService.updateUser(eq(OWNER_ID), any(), eq(ADMIN_SUB), eq(List.of("admin"))))
                .thenReturn(user(OWNER_ID));

        APIGatewayV2HTTPResponse response =
                handler.handleRequest(event(BODY, OWNER_ID, claims(ADMIN_SUB, "[admin]")), null);

        assertEquals(200, response.getStatusCode());
    }

    @Test
    void passesAdminGroupWhenClaimIsJsonArray() {
        when(userService.updateUser(eq(OWNER_ID), any(), eq(ADMIN_SUB), eq(List.of("admin", "staff"))))
                .thenReturn(user(OWNER_ID));

        APIGatewayV2HTTPResponse response = handler.handleRequest(
                event(BODY, OWNER_ID, claims(ADMIN_SUB, "[\"admin\",\"staff\"]")), null);

        assertEquals(200, response.getStatusCode());
    }

    @Test
    void returns403WhenServiceRejectsCaller() throws Exception {
        when(userService.updateUser(anyString(), any(), anyString(), anyList()))
                .thenThrow(new ForbiddenException("You do not have permission."));

        APIGatewayV2HTTPResponse response =
                handler.handleRequest(event(BODY, OWNER_ID, claims(OTHER_SUB, null)), null);

        assertEquals(403, response.getStatusCode());
        assertEquals("Forbidden", body(response).get("error"));
    }

    @Test
    void returns404WhenUserDoesNotExist() {
        when(userService.updateUser(anyString(), any(), anyString(), anyList()))
                .thenThrow(new NotFoundException("User not found."));

        APIGatewayV2HTTPResponse response =
                handler.handleRequest(event(BODY, OWNER_ID, claims(OWNER_ID, null)), null);

        assertEquals(404, response.getStatusCode());
    }

    @Test
    void returns409WhenNewEmailIsTaken() {
        when(userService.updateUser(anyString(), any(), anyString(), anyList()))
                .thenThrow(new ConflictException("Email already registered."));

        APIGatewayV2HTTPResponse response = handler.handleRequest(
                event("{\"email\":\"otro@example.com\"}", OWNER_ID, claims(OWNER_ID, null)), null);

        assertEquals(409, response.getStatusCode());
    }

    @Test
    void returns400WhenBodyHasNoFields() {
        APIGatewayV2HTTPResponse response =
                handler.handleRequest(event("{}", OWNER_ID, claims(OWNER_ID, null)), null);

        assertEquals(400, response.getStatusCode());
        verifyNoInteractions(userService);
    }

    @Test
    void returns400WhenUserIdIsNotUuid() {
        APIGatewayV2HTTPResponse response =
                handler.handleRequest(event(BODY, "123", claims(OWNER_ID, null)), null);

        assertEquals(400, response.getStatusCode());
        verifyNoInteractions(userService);
    }
}

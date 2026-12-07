package com.example.usersapi.handler;

import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPResponse;
import com.example.usersapi.exception.ForbiddenException;
import com.example.usersapi.exception.NotFoundException;
import com.example.usersapi.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.example.usersapi.handler.EventFixtures.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class DeleteUserHandlerTest {

    private UserService userService;
    private DeleteUserHandler handler;

    @BeforeEach
    void setUp() {
        userService = mock(UserService.class);
        handler = new DeleteUserHandler(userService);
    }

    @Test
    void returns204WhenOwnerDeletes() {
        APIGatewayV2HTTPResponse response =
                handler.handleRequest(event(null, OWNER_ID, claims(OWNER_ID, null)), null);

        assertEquals(204, response.getStatusCode());
        assertNull(response.getBody());
        assertEquals(REQUEST_ID, response.getHeaders().get("X-Request-Id"));
        verify(userService).deleteUser(OWNER_ID, OWNER_ID, List.of());
    }

    @Test
    void returns204WhenAdminDeletes() {
        APIGatewayV2HTTPResponse response =
                handler.handleRequest(event(null, OWNER_ID, claims(ADMIN_SUB, "[admin]")), null);

        assertEquals(204, response.getStatusCode());
        verify(userService).deleteUser(OWNER_ID, ADMIN_SUB, List.of("admin"));
    }

    @Test
    void returns403WhenServiceRejectsCaller() throws Exception {
        doThrow(new ForbiddenException("You do not have permission."))
                .when(userService).deleteUser(anyString(), anyString(), anyList());

        APIGatewayV2HTTPResponse response =
                handler.handleRequest(event(null, OWNER_ID, claims(OTHER_SUB, null)), null);

        assertEquals(403, response.getStatusCode());
        assertEquals("Forbidden", body(response).get("error"));
    }

    @Test
    void returns404WhenUserDoesNotExist() {
        doThrow(new NotFoundException("User not found."))
                .when(userService).deleteUser(anyString(), anyString(), anyList());

        APIGatewayV2HTTPResponse response =
                handler.handleRequest(event(null, OWNER_ID, claims(OWNER_ID, null)), null);

        assertEquals(404, response.getStatusCode());
    }

    @Test
    void returns400WhenUserIdIsNotUuid() {
        APIGatewayV2HTTPResponse response =
                handler.handleRequest(event(null, "abc", claims(OWNER_ID, null)), null);

        assertEquals(400, response.getStatusCode());
        verifyNoInteractions(userService);
    }
}

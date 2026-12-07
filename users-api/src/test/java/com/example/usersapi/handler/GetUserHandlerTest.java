package com.example.usersapi.handler;

import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPResponse;
import com.example.usersapi.exception.NotFoundException;
import com.example.usersapi.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static com.example.usersapi.handler.EventFixtures.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GetUserHandlerTest {

    private UserService userService;
    private GetUserHandler handler;

    @BeforeEach
    void setUp() {
        userService = mock(UserService.class);
        handler = new GetUserHandler(userService);
    }

    @Test
    void returns200WithUser() throws Exception {
        when(userService.getUserById(OWNER_ID)).thenReturn(user(OWNER_ID));

        APIGatewayV2HTTPResponse response =
                handler.handleRequest(event(null, OWNER_ID, claims(OWNER_ID, null)), null);

        assertEquals(200, response.getStatusCode());
        assertEquals(OWNER_ID, body(response).get("id"));
        assertEquals(REQUEST_ID, response.getHeaders().get("X-Request-Id"));
    }

    @Test
    void returns400WhenUserIdIsNotUuid() {
        APIGatewayV2HTTPResponse response =
                handler.handleRequest(event(null, "no-es-uuid", claims(OWNER_ID, null)), null);

        assertEquals(400, response.getStatusCode());
        verifyNoInteractions(userService);
    }

    @Test
    void returns404WhenUserDoesNotExist() throws Exception {
        when(userService.getUserById(OWNER_ID)).thenThrow(new NotFoundException("User not found."));

        APIGatewayV2HTTPResponse response =
                handler.handleRequest(event(null, OWNER_ID, claims(OWNER_ID, null)), null);

        assertEquals(404, response.getStatusCode());
        assertEquals("Not Found", body(response).get("error"));
    }
}

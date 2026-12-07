package com.example.usersapi.handler;

import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPResponse;
import com.example.usersapi.exception.ConflictException;
import com.example.usersapi.model.CreateUserRequest;
import com.example.usersapi.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static com.example.usersapi.handler.EventFixtures.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class CreateUserHandlerTest {

    private static final String VALID_BODY = """
            {"firstName":"Ada","lastName":"Lovelace","email":"ada@example.com","password":"Str0ng!Pass"}
            """;

    private UserService userService;
    private CreateUserHandler handler;

    @BeforeEach
    void setUp() {
        userService = mock(UserService.class);
        handler = new CreateUserHandler(userService);
    }

    @Test
    void returns201WithLocationAndRequestId() throws Exception {
        when(userService.createUser(any(CreateUserRequest.class))).thenReturn(user(OWNER_ID));

        APIGatewayV2HTTPResponse response = handler.handleRequest(event(VALID_BODY, null, null), null);

        assertEquals(201, response.getStatusCode());
        assertTrue(response.getHeaders().get("Location").endsWith("/users/" + OWNER_ID));
        assertEquals(REQUEST_ID, response.getHeaders().get("X-Request-Id"));
        assertEquals("application/json", response.getHeaders().get("Content-Type"));
        Map<String, Object> body = body(response);
        assertEquals(OWNER_ID, body.get("id"));
        assertFalse(body.containsKey("password"), "la respuesta nunca debe incluir la contraseña");
    }

    @Test
    void returns400WhenBodyIsNull() throws Exception {
        APIGatewayV2HTTPResponse response = handler.handleRequest(event(null, null, null), null);

        assertEquals(400, response.getStatusCode());
        assertEquals(REQUEST_ID, response.getHeaders().get("X-Request-Id"));
        assertFalse(((List<?>) body(response).get("details")).isEmpty());
        verifyNoInteractions(userService);
    }

    @Test
    void returns400WhenBodyIsMalformedJson() {
        APIGatewayV2HTTPResponse response = handler.handleRequest(event("{not json", null, null), null);

        assertEquals(400, response.getStatusCode());
        verifyNoInteractions(userService);
    }

    @Test
    void returns400WhenFieldsAreInvalid() throws Exception {
        String body = """
                {"firstName":"","lastName":"Lovelace","email":"no-es-email","password":"debil"}
                """;

        APIGatewayV2HTTPResponse response = handler.handleRequest(event(body, null, null), null);

        assertEquals(400, response.getStatusCode());
        assertTrue(((List<?>) body(response).get("details")).size() >= 3,
                "debe reportar todas las violaciones juntas");
        verifyNoInteractions(userService);
    }

    @Test
    void returns409WhenEmailAlreadyExists() throws Exception {
        when(userService.createUser(any())).thenThrow(new ConflictException("Email already registered."));

        APIGatewayV2HTTPResponse response = handler.handleRequest(event(VALID_BODY, null, null), null);

        assertEquals(409, response.getStatusCode());
        assertEquals("Conflict", body(response).get("error"));
    }

    @Test
    void returns500OnUnexpectedError() throws Exception {
        when(userService.createUser(any())).thenThrow(new RuntimeException("cognito caído"));

        APIGatewayV2HTTPResponse response = handler.handleRequest(event(VALID_BODY, null, null), null);

        assertEquals(500, response.getStatusCode());
        assertFalse(response.getBody().contains("cognito caído"), "no debe filtrar detalles internos");
    }
}

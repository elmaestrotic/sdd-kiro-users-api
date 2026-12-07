package com.example.usersapi.handler;

import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPEvent;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPResponse;
import com.example.usersapi.model.User;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.HashMap;
import java.util.Map;

/** Construye eventos de API Gateway HTTP API (payload v2) para las pruebas de los handlers. */
final class EventFixtures {

    static final String REQUEST_ID = "req-test-001";
    static final String OWNER_ID = "d290f1ee-6c54-4b01-90e6-d701748f0851";
    static final String OTHER_SUB = "7c9e6679-7425-40de-944b-e07fc1f90ae7";
    static final String ADMIN_SUB = "3fa85f64-5717-4562-b3fc-2c963f66afa6";

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private EventFixtures() {
    }

    static APIGatewayV2HTTPEvent event(String body, String userId, Map<String, String> claims) {
        APIGatewayV2HTTPEvent event = new APIGatewayV2HTTPEvent();
        event.setBody(body);
        if (userId != null) {
            Map<String, String> path = new HashMap<>();
            path.put("userId", userId);
            event.setPathParameters(path);
        }

        APIGatewayV2HTTPEvent.RequestContext ctx = new APIGatewayV2HTTPEvent.RequestContext();
        ctx.setRequestId(REQUEST_ID);
        if (claims != null) {
            APIGatewayV2HTTPEvent.RequestContext.Authorizer.JWT jwt =
                    new APIGatewayV2HTTPEvent.RequestContext.Authorizer.JWT();
            jwt.setClaims(claims);
            APIGatewayV2HTTPEvent.RequestContext.Authorizer authorizer =
                    new APIGatewayV2HTTPEvent.RequestContext.Authorizer();
            authorizer.setJwt(jwt);
            ctx.setAuthorizer(authorizer);
        }
        event.setRequestContext(ctx);
        return event;
    }

    static Map<String, String> claims(String sub, String groups) {
        Map<String, String> claims = new HashMap<>();
        claims.put("sub", sub);
        if (groups != null) {
            claims.put("cognito:groups", groups);
        }
        return claims;
    }

    static User user(String id) {
        User user = new User();
        user.setId(id);
        user.setFirstName("Ada");
        user.setLastName("Lovelace");
        user.setEmail("ada@example.com");
        user.setCreatedAt("2026-12-07T10:00:00-05:00");
        return user;
    }

    static Map<String, Object> body(APIGatewayV2HTTPResponse response) throws Exception {
        return MAPPER.readValue(response.getBody(), new TypeReference<Map<String, Object>>() {});
    }
}

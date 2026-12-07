package com.example.usersapi.util;

import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPEvent;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Lee los claims del JWT que API Gateway (HTTP API, JWT authorizer) deja en el evento.
 *
 * API Gateway entrega los claims de tipo arreglo como un String. Según el caso llega como
 * JSON valido ("[\"admin\",\"users\"]") o con el formato propio de API Gateway, sin comillas
 * y separado por espacios ("[admin users]"). Este parser acepta ambos.
 */
public final class ClaimsParser {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private ClaimsParser() {
    }

    /** Claims del JWT, o un mapa vacio si el evento no trae authorizer. */
    public static Map<String, String> claims(APIGatewayV2HTTPEvent event) {
        if (event == null
                || event.getRequestContext() == null
                || event.getRequestContext().getAuthorizer() == null
                || event.getRequestContext().getAuthorizer().getJwt() == null
                || event.getRequestContext().getAuthorizer().getJwt().getClaims() == null) {
            return Collections.emptyMap();
        }
        return event.getRequestContext().getAuthorizer().getJwt().getClaims();
    }

    /** Claim "sub" del llamador, o null si no viene. */
    public static String callerSub(APIGatewayV2HTTPEvent event) {
        return claims(event).get("sub");
    }

    /** Grupos de Cognito del llamador (claim "cognito:groups"); lista vacia si no tiene. */
    public static List<String> callerGroups(APIGatewayV2HTTPEvent event) {
        return parseGroups(claims(event).get("cognito:groups"));
    }

    static List<String> parseGroups(String claim) {
        if (claim == null || claim.isBlank()) {
            return Collections.emptyList();
        }
        String value = claim.trim();

        // 1) JSON valido: ["admin","users"]
        try {
            List<String> parsed = MAPPER.readValue(value, new TypeReference<List<String>>() {});
            return parsed.stream()
                    .filter(g -> g != null && !g.isBlank())
                    .map(String::trim)
                    .toList();
        } catch (Exception ignored) {
            // no es JSON: se intenta el formato de API Gateway
        }

        // 2) Formato API Gateway: [admin users]  (o un grupo suelto: admin)
        if (value.startsWith("[") && value.endsWith("]")) {
            value = value.substring(1, value.length() - 1);
        }
        return Arrays.stream(value.split("[\\s,]+"))
                .map(g -> g.replace("\"", "").trim())
                .filter(g -> !g.isEmpty())
                .toList();
    }
}

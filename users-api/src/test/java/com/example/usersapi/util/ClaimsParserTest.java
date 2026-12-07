package com.example.usersapi.util;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ClaimsParserTest {

    @Test
    void emptyWhenClaimMissing() {
        assertEquals(List.of(), ClaimsParser.parseGroups(null));
        assertEquals(List.of(), ClaimsParser.parseGroups("  "));
        assertEquals(List.of(), ClaimsParser.parseGroups("[]"));
    }

    @Test
    void parsesJsonArray() {
        assertEquals(List.of("admin", "staff"), ClaimsParser.parseGroups("[\"admin\",\"staff\"]"));
    }

    @Test
    void parsesApiGatewayFormat() {
        assertEquals(List.of("admin"), ClaimsParser.parseGroups("[admin]"));
        assertEquals(List.of("admin", "staff"), ClaimsParser.parseGroups("[admin staff]"));
    }

    @Test
    void parsesSingleBareGroup() {
        assertEquals(List.of("admin"), ClaimsParser.parseGroups("admin"));
    }
}

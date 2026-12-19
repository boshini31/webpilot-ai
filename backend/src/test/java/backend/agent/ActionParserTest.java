package backend.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ActionParserTest {

    private final ActionParser parser = new ActionParser();

    @Test
    void parsesValidAction() {
        ActionParser.ParseResult r = parser.parse(
                "{\"action\":\"OPEN_LINK\",\"targetId\":\"L3\",\"argument\":null,\"reason\":\"See projects\"}");
        assertTrue(r.ok());
        assertEquals(ActionType.OPEN_LINK, r.action().type());
        assertEquals("L3", r.action().targetId());
    }

    @Test
    void rejectsUnknownActionType() {
        assertFalse(parser.parse("{\"action\":\"DELETE_ACCOUNT\",\"targetId\":null,"
                + "\"argument\":null,\"reason\":\"x\"}").ok());
    }

    @Test
    void rejectsBadTargetId() {
        assertFalse(parser.parse("{\"action\":\"OPEN_LINK\",\"targetId\":\"http://169.254.169.254\","
                + "\"argument\":null,\"reason\":\"x\"}").ok());
        assertFalse(parser.parse("{\"action\":\"OPEN_LINK\",\"targetId\":\"L1; DROP TABLE\","
                + "\"argument\":null,\"reason\":\"x\"}").ok());
    }

    @Test
    void rejectsMalformedJson() {
        assertFalse(parser.parse("Sure! I will open the first link.").ok());
    }

    @Test
    void cleansReasonText() {
        ActionParser.ParseResult r = parser.parse("{\"action\":\"GO_BACK\",\"targetId\":null,"
                + "\"argument\":null,\"reason\":\"<b>go</b> back\"}");
        assertTrue(r.ok());
        assertFalse(r.action().reason().contains("<"));
    }

    @Test
    void parsesSearchAction() {
        ActionParser.ParseResult r = parser.parse(
                "{\"action\":\"SEARCH\",\"targetId\":null,\"argument\":\"java course\",\"reason\":\"Find courses\"}");
        assertTrue(r.ok());
        assertEquals(ActionType.SEARCH, r.action().type());
        assertEquals("java course", r.action().argument());
    }
}
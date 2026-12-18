package tictactoe.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Unit tests of the line protocol parser (shared by client and server). */
class MessageTest {

    @Test
    void encodeSimpleMessage() {
        assertEquals("LOGIN|alice|pw", new Message("LOGIN", "alice", "pw").encode());
        assertEquals("LOGOUT", new Message("LOGOUT").encode());
    }

    @Test
    void decodeSimpleMessage() throws Exception {
        Message m = Message.decode("MOVE|4");
        assertEquals("MOVE", m.getCommand());
        assertEquals(List.of("4"), m.getArgs());
        assertEquals(4, m.intArg(0));
    }

    @Test
    void separatorAndNewlineInsideChatAreEscaped() throws Exception {
        String text = "a|b\\c\nnew line|";
        Message m = new Message("CHAT", text);
        String line = m.encode();
        assertEquals(-1, line.indexOf('\n'), "encoded line must not contain a newline");
        assertEquals(1, line.chars().filter(c -> c == '|').count(), "only one real separator");
        assertEquals(text, Message.decode(line).arg(0));
    }

    @Test
    void emptyArgumentsAreKept() throws Exception {
        Message m = Message.decode("CHAT_MSG|bob|");
        assertEquals(List.of("bob", ""), m.getArgs());
    }

    @Test
    void unicodeRoundTrip() throws Exception {
        String t = "halo apa kabar? \u00e9\u00e8 \u4f60\u597d";
        assertEquals(t, Message.decode(new Message("CHAT", t).encode()).arg(0));
    }

    @Test
    void malformedLinesAreRejected() {
        assertThrows(ProtocolException.class, () -> Message.decode(""));
        assertThrows(ProtocolException.class, () -> Message.decode("   "));
        assertThrows(ProtocolException.class, () -> Message.decode("login|x"));     // lower case command
        assertThrows(ProtocolException.class, () -> Message.decode("|x"));          // empty command
        assertThrows(ProtocolException.class, () -> Message.decode("CHAT|abc\\"));  // dangling escape
        assertThrows(ProtocolException.class, () -> Message.decode("CHAT|\\x"));    // unknown escape
        assertThrows(ProtocolException.class, () -> Message.decode(null));
    }

    @Test
    void missingOrWrongArgumentsAreReported() throws Exception {
        Message m = Message.decode("MOVE|abc");
        assertThrows(ProtocolException.class, () -> m.intArg(0));
        assertThrows(ProtocolException.class, () -> m.arg(1));
    }
}

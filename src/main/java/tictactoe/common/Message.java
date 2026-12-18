package tictactoe.common;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * One protocol message: a command name followed by zero or more arguments.
 * On the wire a message is a single text line: COMMAND|arg1|arg2|...
 * The characters '\', '|', CR and LF inside an argument are escaped,
 * so any chat text can be sent safely.
 */
public final class Message {

    public static final char SEPARATOR = '|';

    private final String command;
    private final List<String> args;

    public Message(String command, String... args) {
        this(command, List.of(args));
    }

    public Message(String command, List<String> args) {
        if (command == null || command.isEmpty()) {
            throw new IllegalArgumentException("command must not be empty");
        }
        this.command = command;
        this.args = Collections.unmodifiableList(new ArrayList<>(args));
    }

    public String getCommand() {
        return command;
    }

    public List<String> getArgs() {
        return args;
    }

    public int argCount() {
        return args.size();
    }

    /** Returns argument i, or throws ProtocolException if it does not exist. */
    public String arg(int i) throws ProtocolException {
        if (i < 0 || i >= args.size()) {
            throw new ProtocolException(command + " needs at least " + (i + 1) + " argument(s)");
        }
        return args.get(i);
    }

    public int intArg(int i) throws ProtocolException {
        String s = arg(i);
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            throw new ProtocolException("argument " + i + " of " + command + " is not a number: " + s);
        }
    }

    /** Encodes this message as one line (without the line terminator). */
    public String encode() {
        StringBuilder sb = new StringBuilder(command);
        for (String a : args) {
            sb.append(SEPARATOR).append(escape(a == null ? "" : a));
        }
        return sb.toString();
    }

    /** Parses one received line into a Message. */
    public static Message decode(String line) throws ProtocolException {
        if (line == null) {
            throw new ProtocolException("null line");
        }
        if (line.isBlank()) {
            throw new ProtocolException("empty line");
        }
        List<String> parts = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '\\') {
                if (i + 1 >= line.length()) {
                    throw new ProtocolException("dangling escape character");
                }
                char n = line.charAt(++i);
                switch (n) {
                    case '\\': cur.append('\\'); break;
                    case 'p': cur.append('|'); break;
                    case 'n': cur.append('\n'); break;
                    case 'r': cur.append('\r'); break;
                    default: throw new ProtocolException("unknown escape \\" + n);
                }
            } else if (c == SEPARATOR) {
                parts.add(cur.toString());
                cur.setLength(0);
            } else {
                cur.append(c);
            }
        }
        parts.add(cur.toString());
        String cmd = parts.get(0).trim();
        if (cmd.isEmpty() || !cmd.matches("[A-Z_]+")) {
            throw new ProtocolException("invalid command name: '" + cmd + "'");
        }
        return new Message(cmd, parts.subList(1, parts.size()));
    }

    static String escape(String s) {
        StringBuilder sb = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\\': sb.append("\\\\"); break;
                case '|': sb.append("\\p"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                default: sb.append(c);
            }
        }
        return sb.toString();
    }

    @Override
    public String toString() {
        return encode();
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof Message)) {
            return false;
        }
        Message m = (Message) o;
        return command.equals(m.command) && args.equals(m.args);
    }

    @Override
    public int hashCode() {
        return command.hashCode() * 31 + args.hashCode();
    }
}

package tictactoe.common;

/** Input rules shared by the GUI (early feedback) and the server (real check). */
public final class Validation {

    private Validation() {
    }

    /** 3-16 chars: letters, digits, underscore. */
    public static boolean isValidUsername(String u) {
        return u != null && u.matches("[A-Za-z0-9_]{3,16}");
    }

    /** 4-64 chars, no line breaks. */
    public static boolean isValidPassword(String p) {
        return p != null && p.length() >= 4 && p.length() <= 64 && p.indexOf('\n') < 0 && p.indexOf('\r') < 0;
    }
}

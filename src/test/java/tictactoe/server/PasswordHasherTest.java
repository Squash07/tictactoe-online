package tictactoe.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PasswordHasherTest {

    @Test
    void samePasswordAndSaltGiveSameHash() {
        String salt = PasswordHasher.newSalt();
        assertEquals(PasswordHasher.hash("secret", salt), PasswordHasher.hash("secret", salt));
    }

    @Test
    void differentSaltsGiveDifferentHashes() {
        assertNotEquals(PasswordHasher.hash("secret", PasswordHasher.newSalt()),
                PasswordHasher.hash("secret", PasswordHasher.newSalt()));
    }

    @Test
    void verifyAcceptsRightAndRejectsWrongPassword() {
        String salt = PasswordHasher.newSalt();
        String h = PasswordHasher.hash("secret", salt);
        assertTrue(PasswordHasher.verify("secret", salt, h));
        assertFalse(PasswordHasher.verify("Secret", salt, h));
        assertFalse(h.contains("secret"), "hash must not contain the password");
    }
}

package com.ctos.buddy.link;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class ServerAddressTest {
    @Test
    void usesHttpsWhenNoSchemeIsTyped() {
        assertEquals("https://ctos.example.org", ServerAddress.normalize("  ctos.example.org/ "));
        assertEquals("https://10.0.0.2:8443", ServerAddress.normalize("10.0.0.2:8443"));
    }

    @Test
    void keepsPlainHttpWhenItIsTypedOnPurpose() {
        assertEquals("http://10.0.0.2:8080", ServerAddress.normalize("HTTP://10.0.0.2:8080/"));
    }

    @Test
    void refusesWhatIsNotAServerAddress() {
        for (String input : new String[] {"", "   ", "ftp://host", "https://", "https://user:pw@host", "host?x=1", "two words"}) {
            assertThrows(IllegalArgumentException.class, () -> ServerAddress.normalize(input), input);
        }
    }
}

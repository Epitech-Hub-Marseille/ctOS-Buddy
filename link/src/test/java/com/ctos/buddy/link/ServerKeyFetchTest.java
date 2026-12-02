package com.ctos.buddy.link;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class ServerKeyFetchTest {
    private HttpServer server;

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private Enrollment serverAnswering(int status, String body, String location) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1/server-key", exchange -> {
            if (location != null) {
                exchange.getResponseHeaders().add("Location", location);
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream output = exchange.getResponseBody()) {
                output.write(bytes);
            }
        });
        server.start();
        return new Enrollment("http://127.0.0.1:" + server.getAddress().getPort());
    }

    private static JsonObject fixture() throws IOException {
        try (InputStreamReader reader = new InputStreamReader(
                ServerKeyFetchTest.class.getResourceAsStream("/link-fixture.json"), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    @Test
    void computesTheFingerprintItselfWhateverTheServerClaims() throws Exception {
        String key = fixture().get("serverPublicKey").getAsString();
        ServerKeyOffer offer = serverAnswering(200, "{\"publicKey\":\"" + key + "\",\"fingerprint\":\"0000\"}", null).fetchServerKey();
        assertEquals(key, offer.publicKey);
        assertEquals(LinkKeys.formatFingerprint(LinkKeys.fingerprint(LinkKeys.decodePublicKey(key))), offer.fingerprint);
    }

    @Test
    void refusesAnAnswerThatIsNotAKey() throws Exception {
        Enrollment enrollment = serverAnswering(200, "{\"publicKey\":\"bm90IGEga2V5\"}", null);
        assertThrows(IOException.class, enrollment::fetchServerKey);
    }

    @Test
    void refusesAWebPage() throws Exception {
        Enrollment enrollment = serverAnswering(200, "<html></html>", null);
        assertThrows(IOException.class, enrollment::fetchServerKey);
    }

    @Test
    void doesNotFollowARedirectToAnotherHost() throws Exception {
        Enrollment enrollment = serverAnswering(302, "", "http://127.0.0.1:1/api/v1/server-key");
        IOException error = assertThrows(IOException.class, enrollment::fetchServerKey);
        assertEquals("the server answered HTTP 302", error.getMessage());
    }
}

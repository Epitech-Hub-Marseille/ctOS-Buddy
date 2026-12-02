package com.ctos.buddy.link;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class EnrollmentTest {
    @Test
    void connectsToTheDeviceChannelUnderApi() {
        assertEquals("wss://ctos.example.org/api/ws/device", Enrollment.deviceSocketUrl("https://ctos.example.org/"));
        assertEquals("ws://10.0.0.2:8080/api/ws/device", Enrollment.deviceSocketUrl("http://10.0.0.2:8080"));
    }
}

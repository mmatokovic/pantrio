package dev.mmatokovic.pantrio.infra.security;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;

class BrowserWriteGuardShould {

    @Test
    void allowMachineClientWithoutBrowserHeaders() {
        assertThat(BrowserWriteGuard.permits(writeRequest())).isTrue();
    }

    @Test
    void allowSameOriginBrowserWrites() {
        var request = writeRequest();
        request.addHeader("Sec-Fetch-Site", "same-origin");
        request.addHeader(HttpHeaders.ORIGIN, "https://pantry.example");
        assertThat(BrowserWriteGuard.permits(request)).isTrue();
    }

    @Test
    void allowSameOriginRefererAsFallback() {
        var request = writeRequest();
        request.addHeader(HttpHeaders.REFERER, "https://pantry.example/swagger-ui/index.html");
        assertThat(BrowserWriteGuard.permits(request)).isTrue();
    }

    @Test
    void refuseBrowserWritesOutsideTheConfiguredOrigin() {
        var request = writeRequest();
        request.addHeader(HttpHeaders.ORIGIN, "https://inventory.example");
        assertThat(BrowserWriteGuard.permits(request)).isFalse();
    }

    @Test
    void refuseWritesNotMarkedSameOrigin() {
        var request = writeRequest();
        request.addHeader("Sec-Fetch-Site", "same-site");
        assertThat(BrowserWriteGuard.permits(request)).isFalse();
    }

    @Test
    void allowReadOnlyNavigation() {
        var request = new MockHttpServletRequest("GET", "/api/v1/items");
        request.addHeader("Sec-Fetch-Site", "cross-site");
        assertThat(BrowserWriteGuard.permits(request)).isTrue();
    }

    private static MockHttpServletRequest writeRequest() {
        var request = new MockHttpServletRequest("POST", "/api/v1/items");
        request.setScheme("https");
        request.setServerName("pantry.example");
        request.setServerPort(443);
        return request;
    }
}

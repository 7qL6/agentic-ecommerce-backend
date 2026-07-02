package com.ecommerce.common;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

class ApiKeySecurityFilterTest {

    private final ApiKeySecurityFilter filter = new ApiKeySecurityFilter(
            true,
            "secret-key",
            "admin",
            "/api/v1/health",
            "/api/v1/tool-audits,/api/v1/observability,/api/v1/mcp/health",
            new ObjectMapper().registerModule(new JavaTimeModule()),
            new RateLimitService(false, 120, 60, 60));

    @Test
    void shouldRejectMissingApiKeyWhenSecurityEnabled() throws Exception {
        MockHttpServletResponse response = doFilter("/api/v1/recommend", null, "user");

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentAsString()).contains("Missing or invalid API key");
    }

    @Test
    void shouldRejectNonAdminForAdminEndpoint() throws Exception {
        MockHttpServletResponse response = doFilter("/api/v1/tool-audits", "secret-key", "user");

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString()).contains("Admin role required");
    }

    @Test
    void shouldAllowAdminWithValidApiKey() throws Exception {
        MockHttpServletResponse response = doFilter("/api/v1/tool-audits", "secret-key", "admin");

        assertThat(response.getStatus()).isEqualTo(200);
    }

    private MockHttpServletResponse doFilter(String path, String apiKey, String role)
            throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
        request.setRequestURI(path);
        request.addHeader(ApiKeySecurityFilter.USER_ID_HEADER, "user-1");
        request.addHeader(ApiKeySecurityFilter.USER_ROLE_HEADER, role);
        if (apiKey != null) {
            request.addHeader(ApiKeySecurityFilter.API_KEY_HEADER, apiKey);
        }
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response;
    }
}

package sodresoftwares.agendaai.infra.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import sodresoftwares.agendaai.dto.ErrorResponseDTO;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("CustomAuthenticationEntryPoint Tests")
class CustomAuthenticationEntryPointTest {

    private ObjectMapper objectMapper;
    private CustomAuthenticationEntryPoint entryPoint;

    @BeforeEach
    void setUp() {
        objectMapper = JsonMapper.builder().build();
        entryPoint = new CustomAuthenticationEntryPoint(objectMapper);
    }

    @Test
    @DisplayName("Should write standardized 401 ErrorResponseDTO JSON")
    void shouldWriteUnauthorizedErrorResponse() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/users/me");
        MockHttpServletResponse response = new MockHttpServletResponse();

        entryPoint.commence(request, response, new InsufficientAuthenticationException("Full authentication is required"));

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentType()).startsWith(MediaType.APPLICATION_JSON_VALUE);
        assertThat(response.getCharacterEncoding()).isEqualTo(StandardCharsets.UTF_8.name());

        ErrorResponseDTO body = objectMapper.readValue(response.getContentAsString(), ErrorResponseDTO.class);
        assertThat(body.timestamp()).isNotNull();
        assertThat(body.status()).isEqualTo(401);
        assertThat(body.error()).isEqualTo("Unauthorized");
        assertThat(body.errorCode()).isEqualTo("UNAUTHORIZED");
        assertThat(body.message()).isEqualTo("Authentication is required to access this resource.");
        assertThat(body.path()).isEqualTo("/api/users/me");
    }
}

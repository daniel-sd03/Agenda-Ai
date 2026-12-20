package sodresoftwares.agendaai.infra.exception;

import jakarta.persistence.EntityNotFoundException;
import jakarta.persistence.OptimisticLockException;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.security.autoconfigure.SecurityAutoConfiguration;
import org.springframework.boot.security.oauth2.client.autoconfigure.OAuth2ClientAutoConfiguration;
import org.springframework.boot.security.oauth2.client.autoconfigure.servlet.OAuth2ClientWebSecurityAutoConfiguration;
import org.springframework.boot.test.autoconfigure.json.AutoConfigureJsonTesters;
import org.springframework.boot.test.json.JacksonTester;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import sodresoftwares.agendaai.infra.config.WebMvcConfig;
import sodresoftwares.agendaai.infra.security.EmailVerificationInterceptor;
import sodresoftwares.agendaai.infra.security.LgpdConsentInterceptor;
import sodresoftwares.agendaai.infra.security.SecurityFilter;

import java.util.Set;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
        controllers = GlobalExceptionHandlerTest.TestController.class,
        excludeFilters = @ComponentScan.Filter(
                type = FilterType.ASSIGNABLE_TYPE,
                classes = {
                        SecurityFilter.class,
                        WebMvcConfig.class,
                        EmailVerificationInterceptor.class,
                        LgpdConsentInterceptor.class
                }
        ),
        excludeAutoConfiguration = {
                SecurityAutoConfiguration.class,
                OAuth2ClientAutoConfiguration.class,
                OAuth2ClientWebSecurityAutoConfiguration.class
        }
)
@ActiveProfiles("test")
@AutoConfigureMockMvc(addFilters = false)
@AutoConfigureJsonTesters
@Import({
        GlobalExceptionHandlerTest.TestController.class,
        GlobalExceptionHandler.class})
@DisplayName("GlobalExceptionHandler Tests")
class GlobalExceptionHandlerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JacksonTester<Object> jsonTester;

    @RestController
    @RequestMapping("/test")
    static class TestController {

        @PostMapping("/app-exception")
        public void throwAppException() {
            throw new AppException(HttpStatus.CONFLICT, "TEST_CONFLICT_CODE", "Test generic application error");
        }

        @PostMapping("/bad-credentials")
        public void throwBadCredentialsException() {
            throw new BadCredentialsException("Invalid credentials");
        }

        @PostMapping("/authentication-exception")
        public void throwAuthenticationException() {
            throw new DisabledException("Account is disabled");
        }

        @GetMapping("/access-denied")
        public void throwAccessDeniedException() {
            throw new AccessDeniedException("Insufficient permissions");
        }

        @PostMapping("/validation-error")
        public void throwValidationException(@Valid @RequestBody TestDTO dto) {
            // Triggers MethodArgumentNotValidException
        }

        @GetMapping("/constraint-violation")
        public void throwConstraintViolationException() {
            throw new ConstraintViolationException("Invalid parameter", Set.of());
        }

        @PostMapping("/malformed-json")
        public void throwMalformedJson(@RequestBody Object dummy) {
            // Triggers HttpMessageNotReadableException
        }

        @GetMapping("/missing-param")
        public void throwMissingParam(@RequestParam String requiredParam) {
            // Triggers MissingServletRequestParameterException
        }

        @GetMapping("/type-mismatch/{id}")
        public void throwTypeMismatch(@PathVariable Long id) {
            // Triggers MethodArgumentTypeMismatchException
        }

        @GetMapping("/entity-not-found")
        public void throwEntityNotFoundException() {
            throw new EntityNotFoundException("User not found in database");
        }

        @GetMapping("/no-resource-found")
        public void throwNoResourceFoundException() throws NoResourceFoundException {
            throw new NoResourceFoundException(HttpMethod.GET, "/test/no-resource-found", "Resource not found");
        }

        @PostMapping(value = "/json-only", consumes = MediaType.APPLICATION_JSON_VALUE)
        public void jsonOnlyEndpoint(@RequestBody TestDTO dto) {
            // Triggers HttpMediaTypeNotSupportedException when sent with wrong Content-Type
        }

        @PostMapping("/data-integrity-violation")
        public void throwDataIntegrityViolationException() {
            throw new DataIntegrityViolationException("Duplicate key value violates unique constraint");
        }

        @PostMapping("/optimistic-lock")
        public void throwOptimisticLockException() {
            throw new OptimisticLockException("Row was updated or deleted by another transaction");
        }

        @PostMapping("/spring-optimistic-lock")
        public void throwSpringOptimisticLockException() {
            throw new ObjectOptimisticLockingFailureException("User", "user-123");
        }

        @PostMapping("/generic-exception")
        public void throwGenericException() {
            throw new RuntimeException("Test generic error");
        }
    }

    record TestDTO(@NotBlank String name) {}

    @Test
    @DisplayName("Should handle AppException with custom errorCode and status")
    void shouldHandleAppException() throws Exception {
        mockMvc.perform(post("/test/app-exception"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"))
                .andExpect(jsonPath("$.errorCode").value("TEST_CONFLICT_CODE"))
                .andExpect(jsonPath("$.message").value("Test generic application error"))
                .andExpect(jsonPath("$.path").value("/test/app-exception"))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    @DisplayName("Should handle BadCredentialsException with 401 Unauthorized")
    void shouldHandleBadCredentialsException() throws Exception {
        mockMvc.perform(post("/test/bad-credentials"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.errorCode").value("INVALID_CREDENTIALS"))
                .andExpect(jsonPath("$.error").value("Unauthorized"))
                .andExpect(jsonPath("$.message").value("Invalid email or password."))
                .andExpect(jsonPath("$.path").value("/test/bad-credentials"))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    @DisplayName("Should handle generic AuthenticationException with 401 Unauthorized")
    void shouldHandleAuthenticationException() throws Exception {
        mockMvc.perform(post("/test/authentication-exception"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"))
                .andExpect(jsonPath("$.errorCode").value("AUTHENTICATION_FAILED"))
                .andExpect(jsonPath("$.message").value("Authentication failed."))
                .andExpect(jsonPath("$.path").value("/test/authentication-exception"))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    @DisplayName("Should handle AccessDeniedException with 403 Forbidden")
    void shouldHandleAccessDeniedException() throws Exception {
        mockMvc.perform(get("/test/access-denied"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("Forbidden"))
                .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"))
                .andExpect(jsonPath("$.message").value("You do not have permission to access this resource."))
                .andExpect(jsonPath("$.path").value("/test/access-denied"))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    @DisplayName("Should handle MethodArgumentNotValidException with validation errors")
    void shouldHandleValidationException() throws Exception {
        TestDTO invalidDTO = new TestDTO("");

        mockMvc.perform(post("/test/validation-error")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(invalidDTO).getJson()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.message").value("name: must not be blank"))
                .andExpect(jsonPath("$.path").value("/test/validation-error"))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    @DisplayName("Should handle ConstraintViolationException with 400 Bad Request")
    void shouldHandleConstraintViolationException() throws Exception {
        mockMvc.perform(get("/test/constraint-violation"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.path").value("/test/constraint-violation"))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    @DisplayName("Should handle HttpMessageNotReadableException with malformed JSON")
    void shouldHandleHttpMessageNotReadableException() throws Exception {
        mockMvc.perform(post("/test/malformed-json")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{invalid json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.errorCode").value("MALFORMED_JSON"))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Malformed JSON request. Please verify the data format, such as correct date/time patterns (e.g., 'HH:mm'), exact Enum values, and proper JSON syntax."))
                .andExpect(jsonPath("$.path").value("/test/malformed-json"))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    @DisplayName("Should handle MissingServletRequestParameterException")
    void shouldHandleMissingServletRequestParameterException() throws Exception {
        mockMvc.perform(get("/test/missing-param"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.errorCode").value("MISSING_PARAMETER"))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Missing required parameter: requiredParam"))
                .andExpect(jsonPath("$.path").value("/test/missing-param"))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    @DisplayName("Should handle MethodArgumentTypeMismatchException")
    void shouldHandleMethodArgumentTypeMismatchException() throws Exception {
        mockMvc.perform(get("/test/type-mismatch/not-a-number"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.errorCode").value("TYPE_MISMATCH"))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Invalid format for parameter: id"))
                .andExpect(jsonPath("$.path").value("/test/type-mismatch/not-a-number"))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    @DisplayName("Should handle EntityNotFoundException with 404 Not Found")
    void shouldHandleEntityNotFoundException() throws Exception {
        mockMvc.perform(get("/test/entity-not-found"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.errorCode").value("RESOURCE_NOT_FOUND"))
                .andExpect(jsonPath("$.error").value("Not Found"))
                .andExpect(jsonPath("$.message").value("The requested resource was not found."))
                .andExpect(jsonPath("$.path").value("/test/entity-not-found"))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    @DisplayName("Should handle NoResourceFoundException with 404 Not Found")
    void shouldHandleNoResourceFoundException() throws Exception {
        mockMvc.perform(get("/test/no-resource-found"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.errorCode").value("RESOURCE_NOT_FOUND"))
                .andExpect(jsonPath("$.error").value("Not Found"))
                .andExpect(jsonPath("$.message").value("The requested resource was not found."))
                .andExpect(jsonPath("$.path").value("/test/no-resource-found"))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    @DisplayName("Should handle HttpRequestMethodNotSupportedException with 405 Method Not Allowed")
    void shouldHandleMethodNotSupportedException() throws Exception {
        mockMvc.perform(delete("/test/app-exception"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.status").value(405))
                .andExpect(jsonPath("$.error").value("Method Not Allowed"))
                .andExpect(jsonPath("$.errorCode").value("METHOD_NOT_ALLOWED"))
                .andExpect(jsonPath("$.message").value("HTTP method 'DELETE' is not supported for this endpoint."))
                .andExpect(jsonPath("$.path").value("/test/app-exception"))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    @DisplayName("Should handle HttpMediaTypeNotSupportedException with 415 Unsupported Media Type")
    void shouldHandleMediaTypeNotSupportedException() throws Exception {
        mockMvc.perform(post("/test/json-only")
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("plain text"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.status").value(415))
                .andExpect(jsonPath("$.error").value("Unsupported Media Type"))
                .andExpect(jsonPath("$.errorCode").value("UNSUPPORTED_MEDIA_TYPE"))
                .andExpect(jsonPath("$.path").value("/test/json-only"))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    @DisplayName("Should handle DataIntegrityViolationException with 409 Conflict")
    void shouldHandleDataIntegrityViolationException() throws Exception {
        mockMvc.perform(post("/test/data-integrity-violation"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"))
                .andExpect(jsonPath("$.errorCode").value("DATA_INTEGRITY_VIOLATION"))
                .andExpect(jsonPath("$.message").value("Data integrity violation. The operation conflicts with existing data."))
                .andExpect(jsonPath("$.path").value("/test/data-integrity-violation"))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    @DisplayName("Should handle OptimisticLockException with 409 Conflict")
    void shouldHandleOptimisticLockException() throws Exception {
        mockMvc.perform(post("/test/optimistic-lock"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"))
                .andExpect(jsonPath("$.errorCode").value("CONCURRENT_MODIFICATION"))
                .andExpect(jsonPath("$.message").value("The resource was modified concurrently by another request. Please retry."))
                .andExpect(jsonPath("$.path").value("/test/optimistic-lock"))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    @DisplayName("Should handle ObjectOptimisticLockingFailureException with 409 Conflict")
    void shouldHandleObjectOptimisticLockingFailureException() throws Exception {
        mockMvc.perform(post("/test/spring-optimistic-lock"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"))
                .andExpect(jsonPath("$.errorCode").value("CONCURRENT_MODIFICATION"))
                .andExpect(jsonPath("$.message").value("The resource was modified concurrently by another request. Please retry."))
                .andExpect(jsonPath("$.path").value("/test/spring-optimistic-lock"))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    @DisplayName("Should handle generic Exception with 500 Internal Server Error")
    void shouldHandleGenericException() throws Exception {
        mockMvc.perform(post("/test/generic-exception"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.errorCode").value("INTERNAL_SERVER_ERROR"))
                .andExpect(jsonPath("$.error").value("Internal Server Error"))
                .andExpect(jsonPath("$.message").value("An unexpected server error occurred."))
                .andExpect(jsonPath("$.path").value("/test/generic-exception"))
                .andExpect(jsonPath("$.timestamp").exists());
    }
}

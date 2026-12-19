package sodresoftwares.agendaai.controller;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.security.autoconfigure.SecurityAutoConfiguration;
import org.springframework.boot.security.oauth2.client.autoconfigure.OAuth2ClientAutoConfiguration;
import org.springframework.boot.security.oauth2.client.autoconfigure.servlet.OAuth2ClientWebSecurityAutoConfiguration;
import org.springframework.boot.test.autoconfigure.json.AutoConfigureJsonTesters;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.json.JacksonTester;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import sodresoftwares.agendaai.dto.UserRegisterDTO;
import sodresoftwares.agendaai.dto.UserResponseDTO;
import sodresoftwares.agendaai.dto.UserUpdateDTO;
import sodresoftwares.agendaai.infra.exception.AppException;
import sodresoftwares.agendaai.infra.exception.GlobalExceptionHandler;
import sodresoftwares.agendaai.infra.security.SecurityFilter;
import sodresoftwares.agendaai.model.user.User;
import sodresoftwares.agendaai.model.user.UserRole;
import sodresoftwares.agendaai.service.UserService;

import java.time.Instant;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
        controllers = UserController.class,
        excludeFilters = @ComponentScan.Filter(
                type = FilterType.ASSIGNABLE_TYPE,
                classes = SecurityFilter.class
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
        GlobalExceptionHandler.class,
        UserControllerTest.AuthenticationPrincipalResolverConfig.class
})
@DisplayName("UserController Tests")
class UserControllerTest {

    private static final String USER_ID = "user-123";
    private static final Instant CREATED_AT = Instant.parse("2026-12-19T12:00:00Z");

    @TestConfiguration
    static class AuthenticationPrincipalResolverConfig implements WebMvcConfigurer {
        @Override
        public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
            resolvers.add(new AuthenticationPrincipalArgumentResolver());
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JacksonTester<Object> jsonTester;

    @MockitoBean
    private UserService userService;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    // ==================== POST /users ====================

    @Test
    @DisplayName("Should register professional user and return 201 Created with UserResponseDTO")
    void shouldRegisterUserSuccessfully() throws Exception {
        UserRegisterDTO requestDto = new UserRegisterDTO(
                "Maria Silva",
                "maria@agendaai.com",
                "StrongPass123",
                "11999998888"
        );
        UserResponseDTO responseDto = buildUserResponse("Maria Silva", "11999998888", false);

        when(userService.registerProfessional(any(UserRegisterDTO.class), any(HttpServletRequest.class)))
                .thenReturn(responseDto);

        mockMvc.perform(post("/users/professional")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.USER_AGENT, "AgendaAi-Test/1.0")
                        .content(jsonTester.write(requestDto).getJson()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id", is(USER_ID)))
                .andExpect(jsonPath("$.login", is("maria@agendaai.com")))
                .andExpect(jsonPath("$.name", is("Maria Silva")))
                .andExpect(jsonPath("$.phone", is("11999998888")))
                .andExpect(jsonPath("$.role", is("PROFESSIONAL")))
                .andExpect(jsonPath("$.emailVerified", is(false)))
                .andExpect(jsonPath("$.tutorialCompleted", is(false)))
                .andExpect(jsonPath("$.password").doesNotExist());

        verify(userService).registerProfessional(any(UserRegisterDTO.class), any(HttpServletRequest.class));
    }

    @Test
    @DisplayName("Should return 400 VALIDATION_ERROR when register payload is invalid")
    void shouldReturn400WhenRegisterPayloadIsInvalid() throws Exception {
        UserRegisterDTO invalidDto = new UserRegisterDTO("", "not-an-email", "short", null);

        mockMvc.perform(post("/users/professional")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(invalidDto).getJson()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status", is(400)))
                .andExpect(jsonPath("$.errorCode", is("VALIDATION_ERROR")));

        verifyNoInteractions(userService);
    }

    @Test
    @DisplayName("Should return 409 USER_ALREADY_EXISTS when email is already registered")
    void shouldReturn409WhenEmailAlreadyExists() throws Exception {
        UserRegisterDTO requestDto = new UserRegisterDTO(
                "Maria Silva",
                "maria@agendaai.com",
                "StrongPass123",
                null
        );

        when(userService.registerProfessional(any(UserRegisterDTO.class), any(HttpServletRequest.class)))
                .thenThrow(new AppException(HttpStatus.CONFLICT, "USER_ALREADY_EXISTS", "User already exists"));

        mockMvc.perform(post("/users/professional")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(requestDto).getJson()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status", is(409)))
                .andExpect(jsonPath("$.errorCode", is("USER_ALREADY_EXISTS")));
    }

    // ==================== GET /users/me ====================

    @Test
    @DisplayName("Should return 200 OK with current user profile when authenticated")
    void shouldGetCurrentUserSuccessfully() throws Exception {
        authenticateAsUser();
        UserResponseDTO responseDto = buildUserResponse("Maria Silva", "11999998888", false);

        when(userService.getCurrentUser(USER_ID)).thenReturn(responseDto);

        mockMvc.perform(get("/users/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id", is(USER_ID)))
                .andExpect(jsonPath("$.login", is("maria@agendaai.com")))
                .andExpect(jsonPath("$.name", is("Maria Silva")))
                .andExpect(jsonPath("$.role", is("PROFESSIONAL")));

        verify(userService).getCurrentUser(USER_ID);
    }

    @Test
    @DisplayName("Should return 401 UNAUTHORIZED when calling GET /users/me without authentication")
    void shouldReturn401WhenGetCurrentUserUnauthenticated() throws Exception {
        mockMvc.perform(get("/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status", is(401)))
                .andExpect(jsonPath("$.errorCode", is("UNAUTHORIZED")));

        verifyNoInteractions(userService);
    }

    // ==================== PUT /users/me ====================

    @Test
    @DisplayName("Should partially update current user profile and return 200 OK")
    void shouldUpdateCurrentUserSuccessfully() throws Exception {
        authenticateAsUser();
        UserUpdateDTO updateDto = new UserUpdateDTO("Maria Oliveira", "11988887777", true);
        UserResponseDTO responseDto = buildUserResponse("Maria Oliveira", "11988887777", true);

        when(userService.updateCurrentUser(eq(USER_ID), any(UserUpdateDTO.class))).thenReturn(responseDto);

        mockMvc.perform(put("/users/me")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(updateDto).getJson()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name", is("Maria Oliveira")))
                .andExpect(jsonPath("$.phone", is("11988887777")))
                .andExpect(jsonPath("$.tutorialCompleted", is(true)));

        verify(userService).updateCurrentUser(eq(USER_ID), any(UserUpdateDTO.class));
    }

    @Test
    @DisplayName("Should return 400 VALIDATION_ERROR when updating profile with blank name")
    void shouldReturn400WhenUpdateNameIsBlank() throws Exception {
        authenticateAsUser();
        UserUpdateDTO invalidUpdateDto = new UserUpdateDTO("   ", null, null);

        mockMvc.perform(put("/users/me")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(invalidUpdateDto).getJson()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status", is(400)))
                .andExpect(jsonPath("$.errorCode", is("VALIDATION_ERROR")))
                .andExpect(jsonPath("$.message", containsString("name")));

        verifyNoInteractions(userService);
    }

    @Test
    @DisplayName("Should return 401 UNAUTHORIZED when calling PUT /users/me without authentication")
    void shouldReturn401WhenUpdateCurrentUserUnauthenticated() throws Exception {
        UserUpdateDTO updateDto = new UserUpdateDTO("Maria Oliveira", null, null);

        mockMvc.perform(put("/users/me")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(updateDto).getJson()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status", is(401)))
                .andExpect(jsonPath("$.errorCode", is("UNAUTHORIZED")));

        verifyNoInteractions(userService);
    }

    private void authenticateAsUser() {
        User principal = User.builder()
                .id(USER_ID)
                .login("maria@agendaai.com")
                .role(UserRole.PROFESSIONAL)
                .build();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities())
        );
    }

    private UserResponseDTO buildUserResponse(String name, String phone, boolean tutorialCompleted) {
        return new UserResponseDTO(
                USER_ID,
                "maria@agendaai.com",
                name,
                phone,
                UserRole.PROFESSIONAL,
                false,
                tutorialCompleted,
                CREATED_AT
        );
    }
}

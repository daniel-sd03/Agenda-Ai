package sodresoftwares.agendaai.controller;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
import sodresoftwares.agendaai.dto.BusinessCreateDTO;
import sodresoftwares.agendaai.dto.BusinessResponseDTO;
import sodresoftwares.agendaai.dto.BusinessUpdateDTO;
import sodresoftwares.agendaai.dto.WorkingHourItemDTO;
import sodresoftwares.agendaai.dto.WorkingHourResponseDTO;
import sodresoftwares.agendaai.dto.WorkingHoursUpdateDTO;
import sodresoftwares.agendaai.infra.config.WebMvcConfig;
import sodresoftwares.agendaai.infra.exception.AppException;
import sodresoftwares.agendaai.infra.exception.GlobalExceptionHandler;
import sodresoftwares.agendaai.infra.security.EmailVerificationInterceptor;
import sodresoftwares.agendaai.infra.security.LgpdConsentInterceptor;
import sodresoftwares.agendaai.infra.security.SecurityFilter;
import sodresoftwares.agendaai.model.business.BrazilianState;
import sodresoftwares.agendaai.model.user.User;
import sodresoftwares.agendaai.model.user.UserRole;
import sodresoftwares.agendaai.service.BusinessService;
import sodresoftwares.agendaai.service.WorkingHourService;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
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
        controllers = BusinessController.class,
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
        GlobalExceptionHandler.class,
        BusinessControllerTest.AuthenticationPrincipalResolverConfig.class
})
@DisplayName("BusinessController Tests")
class BusinessControllerTest {

    private static final String USER_ID = "user-123";
    private static final String BUSINESS_ID = "biz-123";
    private static final String VALID_CNPJ_MASKED = "11.222.333/0001-81";
    private static final String VALID_CNPJ_DIGITS = "11222333000181";
    private static final Instant CREATED_AT = Instant.parse("2026-12-20T12:00:00Z");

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
    private BusinessService businessService;

    @MockitoBean
    private WorkingHourService workingHourService;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    // ==================== POST /businesses/me ====================

    @ParameterizedTest
    @ValueSource(strings = {
            "52998224725",
            "529.982.247-25",
            "11222333000181",
            "11.222.333/0001-81"
    })
    @DisplayName("Should create business and return 201 Created for valid CPF and CNPJ with or without mask")
    void shouldCreateMyBusinessSuccessfullyWithValidDocuments(String validDocument) throws Exception {
        authenticateAsProfessional();
        BusinessCreateDTO requestDto = buildCreateDTO(validDocument);
        BusinessResponseDTO responseDto = buildBusinessResponse("Clima Frio", "clima-frio");

        when(businessService.createMyBusiness(eq(USER_ID), any(BusinessCreateDTO.class)))
                .thenReturn(responseDto);

        mockMvc.perform(post("/businesses/me")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(requestDto).getJson()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id", is(BUSINESS_ID)))
                .andExpect(jsonPath("$.name", is("Clima Frio")))
                .andExpect(jsonPath("$.slug", is("clima-frio")))
                .andExpect(jsonPath("$.state", is("SP")));

        verify(businessService).createMyBusiness(eq(USER_ID), any(BusinessCreateDTO.class));
    }

    @Test
    @DisplayName("Should return 400 VALIDATION_ERROR when cpfCnpj is null or blank")
    void shouldReturn400WhenCpfCnpjIsMissingOrBlank() throws Exception {
        authenticateAsProfessional();

        mockMvc.perform(post("/businesses/me")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(buildCreateDTO(null)).getJson()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status", is(400)))
                .andExpect(jsonPath("$.errorCode", is("VALIDATION_ERROR")))
                .andExpect(jsonPath("$.message", containsString("cpfCnpj")));

        mockMvc.perform(post("/businesses/me")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(buildCreateDTO("   ")).getJson()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status", is(400)))
                .andExpect(jsonPath("$.errorCode", is("VALIDATION_ERROR")))
                .andExpect(jsonPath("$.message", containsString("cpfCnpj")));

        verifyNoInteractions(businessService);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "52998224700",
            "529.982.247-00",
            "11222333000199",
            "11.222.333/0001-99"
    })
    @DisplayName("Should return 400 VALIDATION_ERROR when CPF or CNPJ has invalid check digits")
    void shouldReturn400WhenCpfOrCnpjHasInvalidCheckDigits(String invalidDocument) throws Exception {
        authenticateAsProfessional();

        mockMvc.perform(post("/businesses/me")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(buildCreateDTO(invalidDocument)).getJson()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status", is(400)))
                .andExpect(jsonPath("$.errorCode", is("VALIDATION_ERROR")))
                .andExpect(jsonPath("$.message", containsString("cpfCnpj")));

        verifyNoInteractions(businessService);
    }

    @Test
    @DisplayName("Should return 400 VALIDATION_ERROR when create payload has invalid slug or missing fields")
    void shouldReturn400WhenCreatePayloadInvalid() throws Exception {
        authenticateAsProfessional();
        BusinessCreateDTO invalidDto = new BusinessCreateDTO(
                "", "invalid slug!", VALID_CNPJ_MASKED, null, "", "SAO",
                null, null, 0, null, 2, null, -1, null, null
        );

        mockMvc.perform(post("/businesses/me")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(invalidDto).getJson()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status", is(400)))
                .andExpect(jsonPath("$.errorCode", is("VALIDATION_ERROR")));

        verifyNoInteractions(businessService);
    }

    @Test
    @DisplayName("Should return 409 BUSINESS_ALREADY_EXISTS when professional already owns a business")
    void shouldReturn409WhenBusinessAlreadyExists() throws Exception {
        authenticateAsProfessional();
        when(businessService.createMyBusiness(eq(USER_ID), any(BusinessCreateDTO.class)))
                .thenThrow(new AppException(HttpStatus.CONFLICT, "BUSINESS_ALREADY_EXISTS", "Already exists"));

        mockMvc.perform(post("/businesses/me")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(buildCreateDTO(VALID_CNPJ_MASKED)).getJson()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status", is(409)))
                .andExpect(jsonPath("$.errorCode", is("BUSINESS_ALREADY_EXISTS")));
    }

    @Test
    @DisplayName("Should return 401 UNAUTHORIZED when creating business without authentication")
    void shouldReturn401WhenCreateUnauthenticated() throws Exception {
        mockMvc.perform(post("/businesses/me")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(buildCreateDTO(VALID_CNPJ_MASKED)).getJson()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode", is("UNAUTHORIZED")));

        verifyNoInteractions(businessService);
    }

    // ==================== GET /businesses/me ====================

    @Test
    @DisplayName("Should return 200 OK with professional business")
    void shouldGetMyBusinessSuccessfully() throws Exception {
        authenticateAsProfessional();
        when(businessService.getMyBusiness(USER_ID))
                .thenReturn(buildBusinessResponse("Clima Frio", "clima-frio"));

        mockMvc.perform(get("/businesses/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id", is(BUSINESS_ID)))
                .andExpect(jsonPath("$.slug", is("clima-frio")));

        verify(businessService).getMyBusiness(USER_ID);
    }

    @Test
    @DisplayName("Should return 404 BUSINESS_NOT_FOUND when business is not registered yet")
    void shouldReturn404WhenBusinessNotFound() throws Exception {
        authenticateAsProfessional();
        when(businessService.getMyBusiness(USER_ID))
                .thenThrow(new AppException(HttpStatus.NOT_FOUND, "BUSINESS_NOT_FOUND", "Business not found."));

        mockMvc.perform(get("/businesses/me"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status", is(404)))
                .andExpect(jsonPath("$.errorCode", is("BUSINESS_NOT_FOUND")));
    }

    // ==================== PUT /businesses/me ====================

    @Test
    @DisplayName("Should update business and return 200 OK")
    void shouldUpdateMyBusinessSuccessfully() throws Exception {
        authenticateAsProfessional();
        BusinessUpdateDTO dto = new BusinessUpdateDTO(
                "Clima Frio Pro", null, null, null,
                null, null, null, null, null, null, null, null, null
        );
        when(businessService.updateMyBusiness(eq(USER_ID), any(BusinessUpdateDTO.class)))
                .thenReturn(buildBusinessResponse("Clima Frio Pro", "clima-frio"));

        mockMvc.perform(put("/businesses/me")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(dto).getJson()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name", is("Clima Frio Pro")))
                .andExpect(jsonPath("$.slug", is("clima-frio")));
    }

    @Test
    @DisplayName("Should return 400 VALIDATION_ERROR when update sends blank name")
    void shouldReturn400WhenUpdateNameIsBlank() throws Exception {
        authenticateAsProfessional();
        BusinessUpdateDTO dto = new BusinessUpdateDTO(
                "   ", null, null, null,
                null, null, null, null, null, null, null, null, null
        );

        mockMvc.perform(put("/businesses/me")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(dto).getJson()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode", is("VALIDATION_ERROR")));

        verifyNoInteractions(businessService);
    }

    @Test
    @DisplayName("Should return 403 INSUFFICIENT_PERMISSIONS when employee lacks BUSINESS_EDIT")
    void shouldReturn403WhenUpdateForbidden() throws Exception {
        authenticateAsProfessional();
        BusinessUpdateDTO dto = new BusinessUpdateDTO(
                "Clima Frio Pro", null, null, null,
                null, null, null, null, null, null, null, null, null
        );
        when(businessService.updateMyBusiness(eq(USER_ID), any(BusinessUpdateDTO.class)))
                .thenThrow(new AppException(HttpStatus.FORBIDDEN, "INSUFFICIENT_PERMISSIONS", "Forbidden"));

        mockMvc.perform(put("/businesses/me")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(dto).getJson()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status", is(403)))
                .andExpect(jsonPath("$.errorCode", is("INSUFFICIENT_PERMISSIONS")));
    }

    // ==================== GET /businesses/me/working-hours ====================

    @Test
    @DisplayName("Should return 200 OK with ordered working hours list")
    void shouldGetMyWorkingHoursSuccessfully() throws Exception {
        authenticateAsProfessional();
        List<WorkingHourResponseDTO> response = List.of(
                new WorkingHourResponseDTO(
                        "wh-1", DayOfWeek.MONDAY, true,
                        LocalTime.of(8, 0), LocalTime.of(18, 0),
                        LocalTime.of(12, 0), LocalTime.of(13, 0)
                )
        );
        when(workingHourService.getMyWorkingHours(USER_ID)).thenReturn(response);

        mockMvc.perform(get("/businesses/me/working-hours"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].dayOfWeek", is("MONDAY")))
                .andExpect(jsonPath("$[0].isActive", is(true)));
    }

    @Test
    @DisplayName("Should return 401 UNAUTHORIZED when getting working hours without authentication")
    void shouldReturn401WhenGetWorkingHoursUnauthenticated() throws Exception {
        mockMvc.perform(get("/businesses/me/working-hours"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode", is("UNAUTHORIZED")));

        verifyNoInteractions(workingHourService);
    }

    // ==================== PUT /businesses/me/working-hours ====================

    @Test
    @DisplayName("Should replace working hours and return 200 OK")
    void shouldReplaceMyWorkingHoursSuccessfully() throws Exception {
        authenticateAsProfessional();
        WorkingHoursUpdateDTO requestDto = new WorkingHoursUpdateDTO(List.of(
                new WorkingHourItemDTO(
                        DayOfWeek.MONDAY, true,
                        LocalTime.of(8, 0), LocalTime.of(18, 0),
                        LocalTime.of(12, 0), LocalTime.of(13, 0)
                )
        ));
        List<WorkingHourResponseDTO> response = List.of(
                new WorkingHourResponseDTO(
                        "wh-1", DayOfWeek.MONDAY, true,
                        LocalTime.of(8, 0), LocalTime.of(18, 0),
                        LocalTime.of(12, 0), LocalTime.of(13, 0)
                )
        );

        when(workingHourService.replaceMyWorkingHours(eq(USER_ID), any(WorkingHoursUpdateDTO.class)))
                .thenReturn(response);

        mockMvc.perform(put("/businesses/me/working-hours")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(requestDto).getJson()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].dayOfWeek", is("MONDAY")));
    }

    @Test
    @DisplayName("Should return 400 VALIDATION_ERROR when workingHours list is null or contains null element")
    void shouldReturn400WhenWorkingHoursListIsNullOrHasNullItem() throws Exception {
        authenticateAsProfessional();

        mockMvc.perform(put("/businesses/me/working-hours")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode", is("VALIDATION_ERROR")));

        mockMvc.perform(put("/businesses/me/working-hours")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"workingHours\":[null]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode", is("VALIDATION_ERROR")));

        verifyNoInteractions(workingHourService);
    }

    @Test
    @DisplayName("Should return 400 INVALID_WORKING_HOURS when service rejects invalid schedule")
    void shouldReturn400WhenWorkingHoursInvalid() throws Exception {
        authenticateAsProfessional();
        WorkingHoursUpdateDTO requestDto = new WorkingHoursUpdateDTO(List.of(
                new WorkingHourItemDTO(
                        DayOfWeek.MONDAY, true,
                        LocalTime.of(18, 0), LocalTime.of(8, 0), null, null
                )
        ));
        when(workingHourService.replaceMyWorkingHours(eq(USER_ID), any(WorkingHoursUpdateDTO.class)))
                .thenThrow(new AppException(HttpStatus.BAD_REQUEST, "INVALID_WORKING_HOURS", "Invalid hours"));

        mockMvc.perform(put("/businesses/me/working-hours")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(requestDto).getJson()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status", is(400)))
                .andExpect(jsonPath("$.errorCode", is("INVALID_WORKING_HOURS")));
    }

    private void authenticateAsProfessional() {
        User principal = User.builder()
                .id(USER_ID)
                .login("pro@agendaai.com")
                .role(UserRole.PROFESSIONAL)
                .emailVerified(true)
                .acceptedLgpdVersion("1.0")
                .build();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities())
        );
    }

    private BusinessCreateDTO buildCreateDTO(String cpfCnpj) {
        return new BusinessCreateDTO(
                "Clima Frio",
                "clima-frio",
                cpfCnpj,
                "01310-100",
                "São Paulo",
                "SP",
                null,
                null,
                20,
                "America/Sao_Paulo",
                60,
                30,
                10,
                90,
                null
        );
    }

    private BusinessResponseDTO buildBusinessResponse(String name, String slug) {
        return new BusinessResponseDTO(
                BUSINESS_ID,
                name,
                slug,
                VALID_CNPJ_DIGITS,
                "01310100",
                "São Paulo",
                BrazilianState.SP,
                null,
                null,
                20,
                "America/Sao_Paulo",
                60,
                30,
                10,
                90,
                null,
                true,
                CREATED_AT,
                null
        );
    }
}

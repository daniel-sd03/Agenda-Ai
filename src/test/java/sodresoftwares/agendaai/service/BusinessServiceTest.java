package sodresoftwares.agendaai.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import sodresoftwares.agendaai.dto.BusinessCreateDTO;
import sodresoftwares.agendaai.dto.BusinessResponseDTO;
import sodresoftwares.agendaai.dto.BusinessUpdateDTO;
import sodresoftwares.agendaai.infra.exception.AppException;
import sodresoftwares.agendaai.mapper.BusinessMapper;
import sodresoftwares.agendaai.model.business.BrazilianState;
import sodresoftwares.agendaai.model.business.Business;
import sodresoftwares.agendaai.model.team.TeamMember;
import sodresoftwares.agendaai.model.team.TeamPermission;
import sodresoftwares.agendaai.model.team.TeamRole;
import sodresoftwares.agendaai.model.user.User;
import sodresoftwares.agendaai.model.user.UserRole;
import sodresoftwares.agendaai.repository.BusinessRepository;
import sodresoftwares.agendaai.repository.TeamMemberRepository;
import sodresoftwares.agendaai.repository.UserRepository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("BusinessService Tests")
class BusinessServiceTest {

    private static final String USER_ID = "user-123";
    private static final String EMPLOYEE_USER_ID = "user-emp-456";
    private static final String BUSINESS_ID = "biz-123";
    private static final String VALID_CNPJ_MASKED = "11.222.333/0001-81";
    private static final String VALID_CNPJ_DIGITS = "11222333000181";
    private static final String VALID_CPF_MASKED = "529.982.247-25";
    private static final String VALID_CPF_DIGITS = "52998224725";
    private static final Instant CREATED_AT = Instant.parse("2026-12-20T12:00:00Z");

    @Mock
    private BusinessRepository businessRepository;

    @Mock
    private TeamMemberRepository teamMemberRepository;

    @Mock
    private TeamMemberService teamMemberService;

    @Mock
    private TeamAuthorizationService teamAuthorizationService;

    @Mock
    private UserRepository userRepository;

    private BusinessService businessService;
    private User owner;

    @BeforeEach
    void setUp() {
        businessService = new BusinessService(
                businessRepository,
                teamMemberRepository,
                teamMemberService,
                teamAuthorizationService,
                userRepository,
                new BusinessMapper()
        );

        owner = User.builder()
                .id(USER_ID)
                .login("pro@agendaai.com")
                .name("Maria Silva")
                .role(UserRole.PROFESSIONAL)
                .isActive(true)
                .emailVerified(true)
                .build();
    }

    // ==================== CREATE TESTS ====================

    @Test
    @DisplayName("Should create business, normalize fields, apply defaults and create OWNER membership")
    void shouldCreateMyBusinessSuccessfully() {
        BusinessCreateDTO dto = new BusinessCreateDTO(
                "  Clima Frio Assistência  ",
                "  Clima-Frio  ",
                VALID_CNPJ_MASKED,
                "01310-100",
                "  São   Paulo  ",
                " mg ",
                new BigDecimal("-23.561414"),
                new BigDecimal("-46.655881"),
                25,
                null,
                null,
                null,
                null,
                null,
                "  90 dias para peças e mão de obra  "
        );

        when(userRepository.findByIdAndIsActiveTrueAndDeletedAtIsNull(USER_ID)).thenReturn(Optional.of(owner));
        when(businessRepository.existsByOwnerId(USER_ID)).thenReturn(false);
        when(teamMemberRepository.existsByUserId(USER_ID)).thenReturn(false);
        when(businessRepository.existsBySlug("clima-frio")).thenReturn(false);
        when(businessRepository.save(any(Business.class))).thenAnswer(invocation -> {
            Business business = invocation.getArgument(0);
            business.setId(BUSINESS_ID);
            business.setCreatedAt(CREATED_AT);
            return business;
        });

        BusinessResponseDTO response = businessService.createMyBusiness(USER_ID, dto);

        ArgumentCaptor<Business> captor = ArgumentCaptor.forClass(Business.class);
        var inOrder = inOrder(businessRepository, teamMemberService);
        inOrder.verify(businessRepository).save(captor.capture());
        inOrder.verify(teamMemberService).createOwner(captor.getValue(), owner);
        Business saved = captor.getValue();

        assertThat(saved.getOwner()).isEqualTo(owner);
        assertThat(saved.getName()).isEqualTo("Clima Frio Assistência");
        assertThat(saved.getSlug()).isEqualTo("clima-frio");
        assertThat(saved.getCpfCnpj()).isEqualTo(VALID_CNPJ_DIGITS);
        assertThat(saved.getPostalCode()).isEqualTo("01310100");
        assertThat(saved.getCity()).isEqualTo("São Paulo");
        assertThat(saved.getState()).isEqualTo(BrazilianState.MG);
        assertThat(saved.getTimezone()).isEqualTo(Business.DEFAULT_TIMEZONE);
        assertThat(saved.getVisitDurationMinutes()).isEqualTo(Business.DEFAULT_VISIT_DURATION_MINUTES);
        assertThat(saved.getReservationHoldMinutes()).isEqualTo(Business.DEFAULT_RESERVATION_HOLD_MINUTES);
        assertThat(saved.getBufferMinutes()).isEqualTo(Business.DEFAULT_BUFFER_MINUTES);
        assertThat(saved.getWarrantyDefaultDays()).isEqualTo(Business.DEFAULT_WARRANTY_DAYS);
        assertThat(saved.getWarrantyTerms()).isEqualTo("90 dias para peças e mão de obra");
        assertThat(saved.isActive()).isTrue();

        assertThat(response.id()).isEqualTo(BUSINESS_ID);
        assertThat(response.slug()).isEqualTo("clima-frio");
        assertThat(response.cpfCnpj()).isEqualTo(VALID_CNPJ_DIGITS);
        assertThat(response.postalCode()).isEqualTo("01310100");
        assertThat(response.city()).isEqualTo("São Paulo");
        assertThat(response.state()).isEqualTo(BrazilianState.MG);
    }

    @Test
    @DisplayName("Should strip mask and store digits only when creating business with valid CPF")
    void shouldCreateMyBusinessWithValidCpf() {
        BusinessCreateDTO dto = new BusinessCreateDTO(
                "Clima Frio", "clima-frio", VALID_CPF_MASKED, null, "São Paulo", "SP",
                null, null, null, null, null, null, null, null, null
        );
        when(userRepository.findByIdAndIsActiveTrueAndDeletedAtIsNull(USER_ID)).thenReturn(Optional.of(owner));
        when(businessRepository.existsByOwnerId(USER_ID)).thenReturn(false);
        when(teamMemberRepository.existsByUserId(USER_ID)).thenReturn(false);
        when(businessRepository.existsBySlug("clima-frio")).thenReturn(false);
        when(businessRepository.save(any(Business.class))).thenAnswer(invocation -> invocation.getArgument(0));

        BusinessResponseDTO response = businessService.createMyBusiness(USER_ID, dto);

        assertThat(response.cpfCnpj()).isEqualTo(VALID_CPF_DIGITS);
        verify(teamMemberService).createOwner(any(Business.class), eq(owner));
    }

    @Test
    @DisplayName("Should throw 400 INVALID_STATE when 2-letter UF does not exist in Brazil")
    void shouldThrowBadRequestOnUnknownTwoLetterState() {
        BusinessCreateDTO dto = new BusinessCreateDTO(
                "Clima Frio", "clima-frio", VALID_CNPJ_MASKED, null, "São Paulo", "XX",
                null, null, null, null, null, null, null, null, null
        );
        when(userRepository.findByIdAndIsActiveTrueAndDeletedAtIsNull(USER_ID)).thenReturn(Optional.of(owner));
        when(businessRepository.existsByOwnerId(USER_ID)).thenReturn(false);
        when(teamMemberRepository.existsByUserId(USER_ID)).thenReturn(false);
        when(businessRepository.existsBySlug("clima-frio")).thenReturn(false);

        assertThatThrownBy(() -> businessService.createMyBusiness(USER_ID, dto))
                .isInstanceOf(AppException.class)
                .hasMessage("State must be a valid Brazilian UF code.")
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(appEx.getErrorCode()).isEqualTo("INVALID_STATE");
                });
    }

    @Test
    @DisplayName("Should throw 404 USER_NOT_FOUND when creating business for missing user")
    void shouldThrowUserNotFoundOnCreate() {
        when(userRepository.findByIdAndIsActiveTrueAndDeletedAtIsNull(USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> businessService.createMyBusiness(USER_ID, buildMinimalCreateDTO("clima-frio")))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
                    assertThat(appEx.getErrorCode()).isEqualTo("USER_NOT_FOUND");
                });

        verifyNoInteractions(businessRepository, teamMemberService);
    }

    @Test
    @DisplayName("Should throw 409 BUSINESS_ALREADY_EXISTS when user already owns a business or is already a team member")
    void shouldThrowConflictWhenUserAlreadyBelongsToBusiness() {
        when(userRepository.findByIdAndIsActiveTrueAndDeletedAtIsNull(USER_ID)).thenReturn(Optional.of(owner));
        when(businessRepository.existsByOwnerId(USER_ID)).thenReturn(false);
        when(teamMemberRepository.existsByUserId(USER_ID)).thenReturn(true);

        assertThatThrownBy(() -> businessService.createMyBusiness(USER_ID, buildMinimalCreateDTO("clima-frio")))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(appEx.getErrorCode()).isEqualTo("BUSINESS_ALREADY_EXISTS");
                });

        verify(businessRepository, never()).save(any());
        verifyNoInteractions(teamMemberService);
    }

    @Test
    @DisplayName("Should throw 409 BUSINESS_SLUG_ALREADY_EXISTS when slug is already taken")
    void shouldThrowConflictWhenSlugAlreadyExists() {
        when(userRepository.findByIdAndIsActiveTrueAndDeletedAtIsNull(USER_ID)).thenReturn(Optional.of(owner));
        when(businessRepository.existsByOwnerId(USER_ID)).thenReturn(false);
        when(teamMemberRepository.existsByUserId(USER_ID)).thenReturn(false);
        when(businessRepository.existsBySlug("clima-frio")).thenReturn(true);

        assertThatThrownBy(() -> businessService.createMyBusiness(USER_ID, buildMinimalCreateDTO("Clima-Frio")))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(appEx.getErrorCode()).isEqualTo("BUSINESS_SLUG_ALREADY_EXISTS");
                });

        verify(businessRepository, never()).save(any());
    }

    @Test
    @DisplayName("Should throw 400 INVALID_CPF_CNPJ when document is blank or has invalid digit count")
    void shouldThrowBadRequestOnInvalidCpfCnpj() {
        BusinessCreateDTO shortDoc = new BusinessCreateDTO(
                "Clima Frio", "clima-frio", "123.456.78", null, "São Paulo", "SP",
                null, null, null, null, null, null, null, null, null
        );
        when(userRepository.findByIdAndIsActiveTrueAndDeletedAtIsNull(USER_ID)).thenReturn(Optional.of(owner));
        when(businessRepository.existsByOwnerId(USER_ID)).thenReturn(false);
        when(teamMemberRepository.existsByUserId(USER_ID)).thenReturn(false);
        when(businessRepository.existsBySlug("clima-frio")).thenReturn(false);

        assertThatThrownBy(() -> businessService.createMyBusiness(USER_ID, shortDoc))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(appEx.getErrorCode()).isEqualTo("INVALID_CPF_CNPJ");
                });
    }

    @Test
    @DisplayName("Should throw 400 INVALID_POSTAL_CODE when postal code has no digits or digit count is not 8")
    void shouldThrowBadRequestOnInvalidPostalCode() {
        BusinessCreateDTO nonDigitCep = new BusinessCreateDTO(
                "Clima Frio", "clima-frio", VALID_CNPJ_MASKED, "abc", "São Paulo", "SP",
                null, null, null, null, null, null, null, null, null
        );
        when(userRepository.findByIdAndIsActiveTrueAndDeletedAtIsNull(USER_ID)).thenReturn(Optional.of(owner));
        when(businessRepository.existsByOwnerId(USER_ID)).thenReturn(false);
        when(teamMemberRepository.existsByUserId(USER_ID)).thenReturn(false);
        when(businessRepository.existsBySlug("clima-frio")).thenReturn(false);

        assertThatThrownBy(() -> businessService.createMyBusiness(USER_ID, nonDigitCep))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(appEx.getErrorCode()).isEqualTo("INVALID_POSTAL_CODE");
                });
    }

    @Test
    @DisplayName("Should throw 400 INVALID_COORDINATES when only latitude is provided")
    void shouldThrowBadRequestOnIncompleteCoordinatesCreate() {
        BusinessCreateDTO dto = new BusinessCreateDTO(
                "Clima Frio", "clima-frio", VALID_CNPJ_MASKED, null, "São Paulo", "SP",
                new BigDecimal("-23.561414"), null, null, null, null, null, null, null, null
        );
        when(userRepository.findByIdAndIsActiveTrueAndDeletedAtIsNull(USER_ID)).thenReturn(Optional.of(owner));
        when(businessRepository.existsByOwnerId(USER_ID)).thenReturn(false);
        when(teamMemberRepository.existsByUserId(USER_ID)).thenReturn(false);
        when(businessRepository.existsBySlug("clima-frio")).thenReturn(false);

        assertThatThrownBy(() -> businessService.createMyBusiness(USER_ID, dto))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(appEx.getErrorCode()).isEqualTo("INVALID_COORDINATES");
                });
    }

    @Test
    @DisplayName("Should throw 400 INVALID_TIMEZONE when timezone identifier is invalid")
    void shouldThrowBadRequestOnInvalidTimezone() {
        BusinessCreateDTO dto = new BusinessCreateDTO(
                "Clima Frio", "clima-frio", VALID_CNPJ_MASKED, null, "São Paulo", "SP",
                null, null, null, "Invalid/Timezone", null, null, null, null, null
        );
        when(userRepository.findByIdAndIsActiveTrueAndDeletedAtIsNull(USER_ID)).thenReturn(Optional.of(owner));
        when(businessRepository.existsByOwnerId(USER_ID)).thenReturn(false);
        when(teamMemberRepository.existsByUserId(USER_ID)).thenReturn(false);
        when(businessRepository.existsBySlug("clima-frio")).thenReturn(false);

        assertThatThrownBy(() -> businessService.createMyBusiness(USER_ID, dto))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(appEx.getErrorCode()).isEqualTo("INVALID_TIMEZONE");
                });
    }

    // ==================== GET TESTS ====================

    @Test
    @DisplayName("Should return active business for any active team member")
    void shouldGetMyBusinessForTeamMember() {
        Business existing = buildExistingBusiness();
        TeamMember staffMember = TeamMember.builder()
                .id("tm-emp")
                .business(existing)
                .role(TeamRole.STAFF)
                .isActive(true)
                .build();
        when(teamAuthorizationService.requireActiveMembership(EMPLOYEE_USER_ID)).thenReturn(staffMember);

        BusinessResponseDTO response = businessService.getMyBusiness(EMPLOYEE_USER_ID);

        assertThat(response.id()).isEqualTo(BUSINESS_ID);
        assertThat(response.name()).isEqualTo("Clima Frio");
        assertThat(response.slug()).isEqualTo("clima-frio");
    }

    @Test
    @DisplayName("Should throw 404 BUSINESS_NOT_FOUND when user has no active business membership")
    void shouldThrowNotFoundOnGetMyBusiness() {
        when(teamAuthorizationService.requireActiveMembership(USER_ID))
                .thenThrow(new AppException(HttpStatus.NOT_FOUND, "BUSINESS_NOT_FOUND", "Business not found."));

        assertThatThrownBy(() -> businessService.getMyBusiness(USER_ID))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
                    assertThat(appEx.getErrorCode()).isEqualTo("BUSINESS_NOT_FOUND");
                });
    }

    // ==================== UPDATE TESTS ====================

    @Test
    @DisplayName("Should partially update business for authorized team member keeping immutable slug and cpfCnpj")
    void shouldPartiallyUpdateBusinessKeepingImmutableSlugAndCpfCnpj() {
        Business existing = buildExistingBusiness();
        TeamMember authorizedMember = TeamMember.builder()
                .id("tm-emp")
                .business(existing)
                .role(TeamRole.STAFF)
                .isActive(true)
                .build();

        when(teamAuthorizationService.requirePermission(EMPLOYEE_USER_ID, TeamPermission.BUSINESS_EDIT))
                .thenReturn(authorizedMember);
        when(businessRepository.findByIdAndIsActiveTrueForUpdate(BUSINESS_ID)).thenReturn(Optional.of(existing));
        when(businessRepository.save(existing)).thenReturn(existing);

        BusinessUpdateDTO dto = new BusinessUpdateDTO(
                "  Clima Frio Pro  ",
                null,
                "  Belo    Horizonte  ",
                " mg ",
                null,
                null,
                30,
                null,
                90,
                null,
                null,
                null,
                null
        );

        BusinessResponseDTO response = businessService.updateMyBusiness(EMPLOYEE_USER_ID, dto);

        assertThat(response.name()).isEqualTo("Clima Frio Pro");
        assertThat(response.slug()).isEqualTo("clima-frio");
        assertThat(response.cpfCnpj()).isEqualTo(VALID_CNPJ_DIGITS);
        assertThat(response.postalCode()).isEqualTo("01310100");
        assertThat(response.city()).isEqualTo("Belo Horizonte");
        assertThat(response.state()).isEqualTo(BrazilianState.MG);
        assertThat(response.serviceRadiusKm()).isEqualTo(30);
        assertThat(response.visitDurationMinutes()).isEqualTo(90);
        verify(businessRepository).save(existing);
    }

    @Test
    @DisplayName("Should throw 403 INSUFFICIENT_PERMISSIONS when employee lacks BUSINESS_EDIT")
    void shouldThrowForbiddenWhenEmployeeLacksBusinessEditPermission() {
        when(teamAuthorizationService.requirePermission(EMPLOYEE_USER_ID, TeamPermission.BUSINESS_EDIT))
                .thenThrow(new AppException(HttpStatus.FORBIDDEN, "INSUFFICIENT_PERMISSIONS", "Forbidden"));

        BusinessUpdateDTO dto = new BusinessUpdateDTO(
                "Clima Frio Pro", null, null, null, null, null, null, null, null, null, null, null, null
        );

        assertThatThrownBy(() -> businessService.updateMyBusiness(EMPLOYEE_USER_ID, dto))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(appEx.getErrorCode()).isEqualTo("INSUFFICIENT_PERMISSIONS");
                });

        verifyNoInteractions(businessRepository);
    }

    @Test
    @DisplayName("Should throw 400 INVALID_STATE when updating with unknown 2-letter UF")
    void shouldThrowBadRequestWhenUpdatingWithUnknownState() {
        Business existing = buildExistingBusiness();
        TeamMember ownerMember = TeamMember.builder().id("tm-1").business(existing).role(TeamRole.OWNER).build();
        when(teamAuthorizationService.requirePermission(USER_ID, TeamPermission.BUSINESS_EDIT)).thenReturn(ownerMember);
        when(businessRepository.findByIdAndIsActiveTrueForUpdate(BUSINESS_ID)).thenReturn(Optional.of(existing));

        BusinessUpdateDTO dto = new BusinessUpdateDTO(
                null, null, null, "XX", null, null, null, null, null, null, null, null, null
        );

        assertThatThrownBy(() -> businessService.updateMyBusiness(USER_ID, dto))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(appEx.getErrorCode()).isEqualTo("INVALID_STATE");
                });

        verify(businessRepository, never()).save(any());
    }

    @Test
    @DisplayName("Should throw 400 INVALID_COORDINATES when updating only longitude")
    void shouldThrowBadRequestWhenUpdatingOnlyLongitude() {
        BusinessUpdateDTO dto = new BusinessUpdateDTO(
                null, null, null, null, null, new BigDecimal("-46.655881"),
                null, null, null, null, null, null, null
        );

        assertThatThrownBy(() -> businessService.updateMyBusiness(USER_ID, dto))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(appEx.getErrorCode()).isEqualTo("INVALID_COORDINATES");
                });

        verifyNoInteractions(teamAuthorizationService, businessRepository);
    }

    private BusinessCreateDTO buildMinimalCreateDTO(String slug) {
        return new BusinessCreateDTO(
                "Clima Frio",
                slug,
                VALID_CNPJ_MASKED,
                null,
                "São Paulo",
                "SP",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null
        );
    }

    private Business buildExistingBusiness() {
        return Business.builder()
                .id(BUSINESS_ID)
                .owner(owner)
                .name("Clima Frio")
                .slug("clima-frio")
                .cpfCnpj(VALID_CNPJ_DIGITS)
                .postalCode("01310100")
                .city("São Paulo")
                .state(BrazilianState.SP)
                .timezone(Business.DEFAULT_TIMEZONE)
                .visitDurationMinutes(60)
                .reservationHoldMinutes(30)
                .bufferMinutes(0)
                .warrantyDefaultDays(90)
                .isActive(true)
                .createdAt(CREATED_AT)
                .build();
    }
}

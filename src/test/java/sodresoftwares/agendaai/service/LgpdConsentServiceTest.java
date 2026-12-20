package sodresoftwares.agendaai.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import sodresoftwares.agendaai.model.user.LgpdConsent;
import sodresoftwares.agendaai.model.user.User;
import sodresoftwares.agendaai.model.user.UserRole;
import sodresoftwares.agendaai.repository.LgpdConsentRepository;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("LgpdConsentService Tests")
class LgpdConsentServiceTest {

    private static final String CURRENT_VERSION = "1.0";
    private static final String USER_ID = "user-123";

    @Mock
    private LgpdConsentRepository lgpdConsentRepository;

    private LgpdConsentService lgpdConsentService;
    private User testUser;

    @BeforeEach
    void setUp() {
        lgpdConsentService = new LgpdConsentService(lgpdConsentRepository, CURRENT_VERSION);
        testUser = User.builder()
                .id(USER_ID)
                .login("pro@agendaai.com")
                .name("Maria Silva")
                .role(UserRole.PROFESSIONAL)
                .build();
    }

    @Test
    @DisplayName("Should register consent for new user using configured version, remoteAddr fallback and User-Agent")
    void shouldRegisterConsentWithRemoteAddrFallback() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("192.168.1.50");
        request.addHeader(HttpHeaders.USER_AGENT, "AgendaAi-Web/1.0");

        lgpdConsentService.registerConsentForNewUser(testUser, request);

        ArgumentCaptor<LgpdConsent> captor = ArgumentCaptor.forClass(LgpdConsent.class);
        verify(lgpdConsentRepository).save(captor.capture());

        LgpdConsent saved = captor.getValue();
        assertThat(saved.getUser()).isEqualTo(testUser);
        assertThat(saved.getTermVersion()).isEqualTo(CURRENT_VERSION);
        assertThat(saved.getIpAddress()).isEqualTo("192.168.1.50");
        assertThat(saved.getUserAgent()).isEqualTo("AgendaAi-Web/1.0");
    }

    @Test
    @DisplayName("Should prioritize CF-Connecting-IP over X-Forwarded-For and remoteAddr")
    void shouldPrioritizeCfConnectingIp() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("CF-Connecting-IP", "  198.51.100.7  ");
        request.addHeader("X-Forwarded-For", "203.0.113.10, 10.0.0.1");
        request.setRemoteAddr("127.0.0.1");

        lgpdConsentService.registerConsentForNewUser(testUser, request);

        ArgumentCaptor<LgpdConsent> captor = ArgumentCaptor.forClass(LgpdConsent.class);
        verify(lgpdConsentRepository).save(captor.capture());
        assertThat(captor.getValue().getIpAddress()).isEqualTo("198.51.100.7");
    }

    @Test
    @DisplayName("Should extract first IP from X-Forwarded-For when CF-Connecting-IP is absent")
    void shouldExtractFirstIpFromXForwardedFor() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Forwarded-For", "  203.0.113.25 , 10.0.0.2, 10.0.0.3");
        request.setRemoteAddr("127.0.0.1");

        lgpdConsentService.registerConsentForNewUser(testUser, request);

        ArgumentCaptor<LgpdConsent> captor = ArgumentCaptor.forClass(LgpdConsent.class);
        verify(lgpdConsentRepository).save(captor.capture());
        assertThat(captor.getValue().getIpAddress()).isEqualTo("203.0.113.25");
    }

    @Test
    @DisplayName("Should truncate extracted IP address to 45 characters")
    void shouldTruncateIpAddressTo45Characters() {
        String longIp = "2001:0db8:85a3:0000:0000:8a2e:0370:7334:extra-segment";
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("CF-Connecting-IP", longIp);

        lgpdConsentService.registerConsentForNewUser(testUser, request);

        ArgumentCaptor<LgpdConsent> captor = ArgumentCaptor.forClass(LgpdConsent.class);
        verify(lgpdConsentRepository).save(captor.capture());
        assertThat(captor.getValue().getIpAddress())
                .hasSize(45)
                .isEqualTo(longIp.substring(0, 45));
    }

    @Test
    @DisplayName("Should persist consent on acceptCurrentTerms when user has not accepted current version yet")
    void shouldPersistConsentOnAcceptCurrentTermsWhenNotYetAccepted() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("203.0.113.10");

        when(lgpdConsentRepository.existsByUserIdAndTermVersion(USER_ID, CURRENT_VERSION)).thenReturn(false);

        String version = lgpdConsentService.acceptCurrentTerms(testUser, request);

        assertThat(version).isEqualTo(CURRENT_VERSION);
        verify(lgpdConsentRepository).existsByUserIdAndTermVersion(USER_ID, CURRENT_VERSION);
        verify(lgpdConsentRepository).save(any(LgpdConsent.class));
    }

    @Test
    @DisplayName("Should be idempotent on acceptCurrentTerms when user already accepted current version")
    void shouldNotDuplicateConsentOnAcceptCurrentTermsWhenAlreadyAccepted() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("203.0.113.10");

        when(lgpdConsentRepository.existsByUserIdAndTermVersion(USER_ID, CURRENT_VERSION)).thenReturn(true);

        String version = lgpdConsentService.acceptCurrentTerms(testUser, request);

        assertThat(version).isEqualTo(CURRENT_VERSION);
        verify(lgpdConsentRepository).existsByUserIdAndTermVersion(USER_ID, CURRENT_VERSION);
        verify(lgpdConsentRepository, never()).save(any());
    }

    @Test
    @DisplayName("Should check whether user has accepted current LGPD terms version")
    void shouldCheckHasAcceptedCurrentTerms() {
        when(lgpdConsentRepository.existsByUserIdAndTermVersion(USER_ID, CURRENT_VERSION)).thenReturn(true);
        when(lgpdConsentRepository.existsByUserIdAndTermVersion("other-user", CURRENT_VERSION)).thenReturn(false);

        assertThat(lgpdConsentService.hasAcceptedCurrentTerms(USER_ID)).isTrue();
        assertThat(lgpdConsentService.hasAcceptedCurrentTerms("other-user")).isFalse();
    }

    @Test
    @DisplayName("Should return latest accepted LGPD version or empty when none exists")
    void shouldReturnLatestAcceptedVersion() {
        LgpdConsent latest = LgpdConsent.builder().id("c-2").user(testUser).termVersion("1.0").build();
        when(lgpdConsentRepository.findTopByUserIdOrderByCreatedAtDesc(USER_ID)).thenReturn(Optional.of(latest));
        when(lgpdConsentRepository.findTopByUserIdOrderByCreatedAtDesc("new-user")).thenReturn(Optional.empty());

        assertThat(lgpdConsentService.getLatestAcceptedVersion(USER_ID)).contains("1.0");
        assertThat(lgpdConsentService.getLatestAcceptedVersion("new-user")).isEmpty();
        assertThat(lgpdConsentService.getCurrentLgpdVersion()).isEqualTo(CURRENT_VERSION);
        assertThat(lgpdConsentService.isCurrentVersion("1.0")).isTrue();
        assertThat(lgpdConsentService.isCurrentVersion("0.9")).isFalse();
        assertThat(lgpdConsentService.isCurrentVersion(null)).isFalse();
    }
}

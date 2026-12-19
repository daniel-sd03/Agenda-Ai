package sodresoftwares.agendaai.controller;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import sodresoftwares.agendaai.dto.AuthenticationDTO;
import sodresoftwares.agendaai.dto.ForgotPasswordDTO;
import sodresoftwares.agendaai.dto.LoginResponseDTO;
import sodresoftwares.agendaai.dto.ResetPasswordDTO;
import sodresoftwares.agendaai.dto.VerifyEmailDTO;
import sodresoftwares.agendaai.infra.exception.AppException;
import sodresoftwares.agendaai.model.user.User;
import sodresoftwares.agendaai.service.AccountVerificationService;
import sodresoftwares.agendaai.service.AuthenticationService;
import sodresoftwares.agendaai.service.RefreshTokenService;

@RestController
@RequestMapping("auth")
@RequiredArgsConstructor
public class AuthenticationController {

    private final AuthenticationService authenticationService;
    private final AccountVerificationService accountVerificationService;
    private final RefreshTokenService refreshTokenService;

    @PostMapping("/login")
    public ResponseEntity<LoginResponseDTO> login(@RequestBody @Valid AuthenticationDTO data) {
        AuthenticationService.AuthTokens tokens = authenticationService.login(data);
        ResponseCookie cookie = refreshTokenService.buildRefreshTokenCookie(tokens.refreshToken());

        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookie.toString())
                .body(new LoginResponseDTO(tokens.accessToken()));
    }

    @PostMapping("/refresh")
    public ResponseEntity<LoginResponseDTO> refresh(
            @CookieValue(name = RefreshTokenService.REFRESH_TOKEN_COOKIE_NAME, required = false) String refreshToken,
            HttpServletResponse response) {
        try {
            AuthenticationService.AuthTokens tokens = authenticationService.refresh(refreshToken);
            ResponseCookie cookie = refreshTokenService.buildRefreshTokenCookie(tokens.refreshToken());
            response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());

            return ResponseEntity.ok(new LoginResponseDTO(tokens.accessToken()));
        } catch (AppException ex) {
            ResponseCookie clearCookie = refreshTokenService.buildClearRefreshTokenCookie();
            response.addHeader(HttpHeaders.SET_COOKIE, clearCookie.toString());
            throw ex;
        }
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @CookieValue(name = RefreshTokenService.REFRESH_TOKEN_COOKIE_NAME, required = false) String refreshToken) {
        authenticationService.logout(refreshToken);
        ResponseCookie clearCookie = refreshTokenService.buildClearRefreshTokenCookie();

        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, clearCookie.toString())
                .build();
    }

    @PostMapping("/verify-email")
    public ResponseEntity<LoginResponseDTO> verifyEmail(
            @AuthenticationPrincipal User authenticatedUser,
            @RequestBody @Valid VerifyEmailDTO data) {
        User user = requireAuthenticatedUser(authenticatedUser);
        String accessToken = accountVerificationService.verifyEmail(user.getId(), data);
        return ResponseEntity.ok(new LoginResponseDTO(accessToken));
    }

    @PostMapping("/resend-verification")
    public ResponseEntity<Void> resendVerification(@AuthenticationPrincipal User authenticatedUser) {
        User user = requireAuthenticatedUser(authenticatedUser);
        accountVerificationService.resendVerification(user.getId());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/forgot-password")
    public ResponseEntity<Void> forgotPassword(@RequestBody @Valid ForgotPasswordDTO data) {
        accountVerificationService.forgotPassword(data);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/reset-password")
    public ResponseEntity<Void> resetPassword(@RequestBody @Valid ResetPasswordDTO data) {
        accountVerificationService.resetPassword(data);
        return ResponseEntity.noContent().build();
    }

    private User requireAuthenticatedUser(User authenticatedUser) {
        if (authenticatedUser == null || authenticatedUser.getId() == null) {
            throw new AppException(
                    HttpStatus.UNAUTHORIZED,
                    "UNAUTHORIZED",
                    "Authentication is required to access this resource."
            );
        }
        return authenticatedUser;
    }
}

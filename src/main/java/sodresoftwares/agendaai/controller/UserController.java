package sodresoftwares.agendaai.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import sodresoftwares.agendaai.dto.ChangePasswordDTO;
import sodresoftwares.agendaai.dto.LoginResponseDTO;
import sodresoftwares.agendaai.dto.UserRegisterDTO;
import sodresoftwares.agendaai.dto.UserResponseDTO;
import sodresoftwares.agendaai.dto.UserUpdateDTO;
import sodresoftwares.agendaai.infra.exception.AppException;
import sodresoftwares.agendaai.model.user.User;
import sodresoftwares.agendaai.service.UserService;

@RestController
@RequestMapping("/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    @PostMapping("/professional")
    public ResponseEntity<UserResponseDTO> registerProfessional(
            @RequestBody @Valid UserRegisterDTO data,
            HttpServletRequest request) {
        UserResponseDTO createdUser = userService.registerProfessional(data, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(createdUser);
    }

    @GetMapping("/me")
    public ResponseEntity<UserResponseDTO> getCurrentUser(@AuthenticationPrincipal User authenticatedUser) {
        User user = requireAuthenticatedUser(authenticatedUser);
        return ResponseEntity.ok(userService.getCurrentUser(user.getId()));
    }

    @PutMapping("/me")
    public ResponseEntity<UserResponseDTO> updateCurrentUser(
            @AuthenticationPrincipal User authenticatedUser,
            @RequestBody @Valid UserUpdateDTO data) {
        User user = requireAuthenticatedUser(authenticatedUser);
        return ResponseEntity.ok(userService.updateCurrentUser(user.getId(), data));
    }

    @PutMapping("/me/password")
    public ResponseEntity<Void> changePassword(
            @AuthenticationPrincipal User authenticatedUser,
            @RequestBody @Valid ChangePasswordDTO data) {
        User user = requireAuthenticatedUser(authenticatedUser);
        userService.changePassword(user.getId(), data);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/me/lgpd-consent")
    public ResponseEntity<LoginResponseDTO> acceptLgpdConsent(
            @AuthenticationPrincipal User authenticatedUser,
            HttpServletRequest request) {
        User user = requireAuthenticatedUser(authenticatedUser);
        String accessToken = userService.acceptLgpdConsent(user.getId(), request);
        return ResponseEntity.ok(new LoginResponseDTO(accessToken));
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

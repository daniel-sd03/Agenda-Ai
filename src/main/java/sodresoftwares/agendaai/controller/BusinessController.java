package sodresoftwares.agendaai.controller;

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
import sodresoftwares.agendaai.dto.BusinessCreateDTO;
import sodresoftwares.agendaai.dto.BusinessResponseDTO;
import sodresoftwares.agendaai.dto.BusinessUpdateDTO;
import sodresoftwares.agendaai.dto.WorkingHourResponseDTO;
import sodresoftwares.agendaai.dto.WorkingHoursUpdateDTO;
import sodresoftwares.agendaai.infra.exception.AppException;
import sodresoftwares.agendaai.model.user.User;
import sodresoftwares.agendaai.service.BusinessService;
import sodresoftwares.agendaai.service.WorkingHourService;

import java.util.List;

@RestController
@RequestMapping("/businesses")
@RequiredArgsConstructor
public class BusinessController {

    private final BusinessService businessService;
    private final WorkingHourService workingHourService;

    @PostMapping("/me")
    public ResponseEntity<BusinessResponseDTO> createMyBusiness(
            @AuthenticationPrincipal User authenticatedUser,
            @RequestBody @Valid BusinessCreateDTO data) {
        User user = requireAuthenticatedUser(authenticatedUser);
        BusinessResponseDTO created = businessService.createMyBusiness(user.getId(), data);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/me")
    public ResponseEntity<BusinessResponseDTO> getMyBusiness(@AuthenticationPrincipal User authenticatedUser) {
        User user = requireAuthenticatedUser(authenticatedUser);
        return ResponseEntity.ok(businessService.getMyBusiness(user.getId()));
    }

    @PutMapping("/me")
    public ResponseEntity<BusinessResponseDTO> updateMyBusiness(
            @AuthenticationPrincipal User authenticatedUser,
            @RequestBody @Valid BusinessUpdateDTO data) {
        User user = requireAuthenticatedUser(authenticatedUser);
        return ResponseEntity.ok(businessService.updateMyBusiness(user.getId(), data));
    }

    @GetMapping("/me/working-hours")
    public ResponseEntity<List<WorkingHourResponseDTO>> getMyWorkingHours(
            @AuthenticationPrincipal User authenticatedUser) {
        User user = requireAuthenticatedUser(authenticatedUser);
        return ResponseEntity.ok(workingHourService.getMyWorkingHours(user.getId()));
    }

    @PutMapping("/me/working-hours")
    public ResponseEntity<List<WorkingHourResponseDTO>> replaceMyWorkingHours(
            @AuthenticationPrincipal User authenticatedUser,
            @RequestBody @Valid WorkingHoursUpdateDTO data) {
        User user = requireAuthenticatedUser(authenticatedUser);
        return ResponseEntity.ok(workingHourService.replaceMyWorkingHours(user.getId(), data));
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

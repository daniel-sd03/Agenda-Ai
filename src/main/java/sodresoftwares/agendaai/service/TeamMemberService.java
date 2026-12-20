package sodresoftwares.agendaai.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sodresoftwares.agendaai.dto.TeamMemberCreateDTO;
import sodresoftwares.agendaai.dto.TeamMemberPermissionsUpdateDTO;
import sodresoftwares.agendaai.dto.TeamMemberResponseDTO;
import sodresoftwares.agendaai.dto.TeamMemberUpdateDTO;
import sodresoftwares.agendaai.infra.exception.AppException;
import sodresoftwares.agendaai.mapper.TeamMemberMapper;
import sodresoftwares.agendaai.model.business.Business;
import sodresoftwares.agendaai.model.team.TeamMember;
import sodresoftwares.agendaai.model.team.TeamMemberPermission;
import sodresoftwares.agendaai.model.team.TeamMemberPermissionId;
import sodresoftwares.agendaai.model.team.TeamPermission;
import sodresoftwares.agendaai.model.team.TeamRole;
import sodresoftwares.agendaai.model.user.User;
import sodresoftwares.agendaai.model.user.UserRole;
import sodresoftwares.agendaai.repository.RefreshTokenRepository;
import sodresoftwares.agendaai.repository.TeamMemberPermissionRepository;
import sodresoftwares.agendaai.repository.TeamMemberRepository;
import sodresoftwares.agendaai.repository.UserRepository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

@Service
@Slf4j
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TeamMemberService {

    private static final Pattern USERNAME_PATTERN = Pattern.compile("^[a-z0-9]+(?:[._-][a-z0-9]+)*$");
    private static final int POSTAL_CODE_LENGTH = 8;

    private static final Comparator<TeamMember> TEAM_MEMBER_COMPARATOR =
            Comparator.comparingInt((TeamMember tm) -> tm.getRole() == TeamRole.OWNER ? 0 : 1)
                    .thenComparing(tm -> tm.getUser().getName(), String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(TeamMember::getCreatedAt, Comparator.nullsLast(Comparator.naturalOrder()));

    private final TeamMemberRepository teamMemberRepository;
    private final TeamMemberPermissionRepository teamMemberPermissionRepository;
    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final TeamAuthorizationService teamAuthorizationService;
    private final PasswordEncoder passwordEncoder;
    private final TeamMemberMapper teamMemberMapper;

    @Transactional
    public TeamMember createOwner(Business business, User owner) {
        TeamMember ownerMember = TeamMember.builder()
                .business(business)
                .user(owner)
                .role(TeamRole.OWNER)
                .isActive(true)
                .build();

        TeamMember savedOwner = teamMemberRepository.save(ownerMember);
        log.info("Created OWNER team membership id={} for businessId={}", savedOwner.getId(), business.getId());
        return savedOwner;
    }

    public TeamMemberResponseDTO getMyMembership(String userId) {
        TeamMember member = teamAuthorizationService.requireActiveMembership(userId);
        Set<TeamPermission> effectivePermissions = teamAuthorizationService.getEffectivePermissions(member);
        return teamMemberMapper.toResponseDTO(member, member.getUser(), effectivePermissions);
    }

    @Transactional
    public TeamMemberResponseDTO createTeamMember(String actorUserId, TeamMemberCreateDTO data) {
        TeamMember actor = teamAuthorizationService.requirePermission(actorUserId, TeamPermission.TEAM_CREATE);

        if (!data.password().equals(data.confirmPassword())) {
            log.warn("Team member creation rejected: passwords do not match");
            throw new AppException(
                    HttpStatus.BAD_REQUEST,
                    "PASSWORD_MISMATCH",
                    "Passwords do not match."
            );
        }

        validateCoordinatePair(data.baseLatitude(), data.baseLongitude());
        String normalizedBasePostalCode = normalizeAndValidatePostalCode(data.basePostalCode());
        String normalizedUsername = normalizeAndValidateUsername(data.username());

        Business business = actor.getBusiness();
        String generatedLogin = normalizedUsername + "@" + business.getSlug() + ".com";
        if (userRepository.existsByLogin(generatedLogin)) {
            log.warn("Team member creation rejected: generated login already exists");
            throw new AppException(
                    HttpStatus.CONFLICT,
                    "USER_ALREADY_EXISTS",
                    "A user with this username already exists for this business."
            );
        }

        User newUser = User.builder()
                .login(generatedLogin)
                .password(passwordEncoder.encode(data.password()))
                .name(data.name().trim())
                .phone(normalizeOptionalText(data.phone()))
                .role(UserRole.PROFESSIONAL)
                .isActive(true)
                .tutorialCompleted(false)
                .emailVerified(true)
                .build();

        User savedUser = userRepository.save(newUser);

        TeamMember newMember = TeamMember.builder()
                .business(business)
                .user(savedUser)
                .role(TeamRole.STAFF)
                .basePostalCode(normalizedBasePostalCode)
                .baseLatitude(data.baseLatitude())
                .baseLongitude(data.baseLongitude())
                .isActive(true)
                .build();

        TeamMember savedMember = teamMemberRepository.save(newMember);
        log.info("Created STAFF team member id={} for businessId={}", savedMember.getId(), business.getId());

        return teamMemberMapper.toResponseDTO(savedMember, savedUser, List.of());
    }

    public List<TeamMemberResponseDTO> listTeamMembers(String actorUserId) {
        TeamMember actor = teamAuthorizationService.requirePermission(actorUserId, TeamPermission.TEAM_VIEW);
        String businessId = actor.getBusiness().getId();

        List<TeamMember> members = teamMemberRepository.findAllWithUserByBusinessId(businessId);
        if (members.isEmpty()) {
            return List.of();
        }

        List<String> nonOwnerIds = members.stream()
                .filter(member -> member.getRole() != TeamRole.OWNER)
                .map(TeamMember::getId)
                .toList();

        Map<String, Set<TeamPermission>> permissionsByMemberId = new HashMap<>();
        if (!nonOwnerIds.isEmpty()) {
            for (TeamMemberPermission tmp : teamMemberPermissionRepository.findAllByIdTeamMemberIdIn(nonOwnerIds)) {
                permissionsByMemberId
                        .computeIfAbsent(tmp.getId().getTeamMemberId(), ignored -> EnumSet.noneOf(TeamPermission.class))
                        .add(tmp.getId().getPermission());
            }
        }

        return members.stream()
                .sorted(TEAM_MEMBER_COMPARATOR)
                .map(member -> {
                    Set<TeamPermission> effectivePermissions = member.getRole() == TeamRole.OWNER
                            ? EnumSet.allOf(TeamPermission.class)
                            : permissionsByMemberId.getOrDefault(member.getId(), EnumSet.noneOf(TeamPermission.class));
                    return teamMemberMapper.toResponseDTO(member, member.getUser(), effectivePermissions);
                })
                .toList();
    }

    public TeamMemberResponseDTO getTeamMember(String actorUserId, String memberId) {
        TeamMember actor = teamAuthorizationService.requirePermission(actorUserId, TeamPermission.TEAM_VIEW);
        TeamMember target = teamMemberRepository
                .findWithUserByIdAndBusinessId(memberId, actor.getBusiness().getId())
                .orElseThrow(() -> {
                    log.warn("Team member lookup failed: member not found in business");
                    return new AppException(
                            HttpStatus.NOT_FOUND,
                            "TEAM_MEMBER_NOT_FOUND",
                            "Team member not found."
                    );
                });

        Set<TeamPermission> effectivePermissions = teamAuthorizationService.getEffectivePermissions(target);
        return teamMemberMapper.toResponseDTO(target, target.getUser(), effectivePermissions);
    }

    @Transactional
    public TeamMemberResponseDTO updateTeamMember(String actorUserId, String memberId, TeamMemberUpdateDTO data) {
        TeamMember actor = teamAuthorizationService.requirePermission(actorUserId, TeamPermission.TEAM_EDIT);

        validateCoordinatePair(data.baseLatitude(), data.baseLongitude());
        validateOptionalPasswordPair(data.newPassword(), data.confirmPassword());

        TeamMember target = teamMemberRepository
                .findWithUserByIdAndBusinessIdForUpdate(memberId, actor.getBusiness().getId())
                .orElseThrow(() -> {
                    log.warn("Team member update failed: member not found in business");
                    return new AppException(
                            HttpStatus.NOT_FOUND,
                            "TEAM_MEMBER_NOT_FOUND",
                            "Team member not found."
                    );
                });

        guardModifiableTarget(actor, target);

        User targetUser = target.getUser();
        boolean shouldRevokeTokens = false;

        if (data.name() != null) {
            if (data.name().isBlank()) {
                log.warn("Team member update rejected: blank name");
                throw new AppException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_USER_NAME",
                        "Name must not be blank."
                );
            }
            targetUser.setName(data.name().trim());
        }

        if (data.phone() != null) {
            targetUser.setPhone(normalizeOptionalText(data.phone()));
        }

        if (data.basePostalCode() != null) {
            target.setBasePostalCode(normalizeAndValidatePostalCode(data.basePostalCode()));
        }

        if (data.baseLatitude() != null && data.baseLongitude() != null) {
            target.setBaseLatitude(data.baseLatitude());
            target.setBaseLongitude(data.baseLongitude());
        }

        if (data.isActive() != null) {
            target.setActive(data.isActive());
            targetUser.setActive(data.isActive());
            if (!data.isActive()) {
                shouldRevokeTokens = true;
            }
        }

        if (data.newPassword() != null) {
            targetUser.setPassword(passwordEncoder.encode(data.newPassword()));
            shouldRevokeTokens = true;
        }

        User savedUser = userRepository.save(targetUser);
        TeamMember savedMember = teamMemberRepository.save(target);

        if (shouldRevokeTokens) {
            int revoked = refreshTokenRepository.revokeAllActiveByUserId(savedUser.getId());
            log.info("Revoked {} refresh tokens after team member update id={}", revoked, savedMember.getId());
        }

        Set<TeamPermission> currentPermissions = teamAuthorizationService.getEffectivePermissions(savedMember);
        log.info("Updated team member id={}", savedMember.getId());

        return teamMemberMapper.toResponseDTO(savedMember, savedUser, currentPermissions);
    }

    @Transactional
    public TeamMemberResponseDTO updateTeamMemberPermissions(
            String actorUserId,
            String memberId,
            TeamMemberPermissionsUpdateDTO data) {
        TeamMember actor = teamAuthorizationService.requirePermission(actorUserId, TeamPermission.TEAM_EDIT);
        TeamMember target = teamMemberRepository
                .findWithUserByIdAndBusinessIdForUpdate(memberId, actor.getBusiness().getId())
                .orElseThrow(() -> {
                    log.warn("Team member permissions update failed: member not found in business");
                    return new AppException(
                            HttpStatus.NOT_FOUND,
                            "TEAM_MEMBER_NOT_FOUND",
                            "Team member not found."
                    );
                });

        guardModifiableTarget(actor, target);

        Set<TeamPermission> currentTargetPermissions = teamAuthorizationService.getEffectivePermissions(target);
        Set<TeamPermission> requestedPermissions = toEnumSet(data.permissions());

        if (actor.getRole() != TeamRole.OWNER) {
            validateNonOwnerPermissionDiff(actor, currentTargetPermissions, requestedPermissions);
        }

        User targetUser = target.getUser();
        String targetMemberId = target.getId();

        teamMemberPermissionRepository.deleteAllByTeamMemberId(targetMemberId);
        if (!requestedPermissions.isEmpty()) {
            TeamMember managedMemberRef = teamMemberRepository.getReferenceById(targetMemberId);
            List<TeamMemberPermission> newPermissionEntities = requestedPermissions.stream()
                    .map(permission -> TeamMemberPermission.builder()
                            .id(new TeamMemberPermissionId(targetMemberId, permission))
                            .teamMember(managedMemberRef)
                            .build())
                    .toList();
            teamMemberPermissionRepository.saveAll(newPermissionEntities);
        }

        log.info("Updated permissions for team member id={}, count={}", targetMemberId, requestedPermissions.size());
        return teamMemberMapper.toResponseDTO(target, targetUser, requestedPermissions);
    }

    @Transactional
    public void deleteTeamMember(String actorUserId, String memberId) {
        TeamMember actor = teamAuthorizationService.requirePermission(actorUserId, TeamPermission.TEAM_DELETE);
        TeamMember target = teamMemberRepository
                .findWithUserByIdAndBusinessIdForUpdate(memberId, actor.getBusiness().getId())
                .orElseThrow(() -> {
                    log.warn("Team member deletion failed: member not found in business");
                    return new AppException(
                            HttpStatus.NOT_FOUND,
                            "TEAM_MEMBER_NOT_FOUND",
                            "Team member not found."
                    );
                });

        guardModifiableTarget(actor, target);

        User targetUser = target.getUser();
        target.setActive(false);
        targetUser.setActive(false);
        targetUser.setDeletedAt(Instant.now());

        userRepository.save(targetUser);
        teamMemberRepository.save(target);

        int revoked = refreshTokenRepository.revokeAllActiveByUserId(targetUser.getId());
        log.info("Soft-deleted team member id={} and revokedRefreshTokens={}", target.getId(), revoked);
    }

    private void guardModifiableTarget(TeamMember actor, TeamMember target) {
        if (target.getRole() == TeamRole.OWNER) {
            log.warn("Team member modification blocked: cannot modify OWNER");
            throw new AppException(
                    HttpStatus.FORBIDDEN,
                    "CANNOT_MODIFY_OWNER",
                    "The business owner cannot be modified or removed."
            );
        }

        if (target.getId().equals(actor.getId())) {
            log.warn("Team member modification blocked: cannot modify self");
            throw new AppException(
                    HttpStatus.FORBIDDEN,
                    "CANNOT_MODIFY_SELF",
                    "You cannot modify or remove your own team membership."
            );
        }
    }

    private void validateNonOwnerPermissionDiff(
            TeamMember actor,
            Set<TeamPermission> currentTargetPermissions,
            Set<TeamPermission> requestedPermissions) {
        Set<TeamPermission> actorPermissions = teamAuthorizationService.getEffectivePermissions(actor);

        Set<TeamPermission> added = EnumSet.copyOf(requestedPermissions);
        added.removeAll(currentTargetPermissions);

        Set<TeamPermission> removed = EnumSet.copyOf(currentTargetPermissions);
        removed.removeAll(requestedPermissions);

        if (!actorPermissions.containsAll(added) || !actorPermissions.containsAll(removed)) {
            log.warn("Team member permissions update rejected: permission escalation attempt");
            throw new AppException(
                    HttpStatus.FORBIDDEN,
                    "INSUFFICIENT_PERMISSIONS",
                    "You can only grant or revoke permissions that you possess."
            );
        }
    }

    private void validateOptionalPasswordPair(String newPassword, String confirmPassword) {
        if (newPassword == null && confirmPassword == null) {
            return;
        }
        if (newPassword == null || confirmPassword == null || !newPassword.equals(confirmPassword)) {
            log.warn("Team member password reset rejected: passwords do not match");
            throw new AppException(
                    HttpStatus.BAD_REQUEST,
                    "PASSWORD_MISMATCH",
                    "Passwords do not match."
            );
        }
    }

    private String normalizeAndValidateUsername(String rawUsername) {
        if (rawUsername == null || rawUsername.isBlank()) {
            log.warn("Team member username validation failed: blank username");
            throw new AppException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_USERNAME",
                    "Username must not be blank."
            );
        }

        String normalized = rawUsername.trim().toLowerCase(Locale.ROOT);
        if (!USERNAME_PATTERN.matcher(normalized).matches()) {
            log.warn("Team member username validation failed: invalid format");
            throw new AppException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_USERNAME",
                    "Username must contain only lowercase letters, numbers, dots, underscores or hyphens."
            );
        }
        return normalized;
    }

    private String normalizeAndValidatePostalCode(String rawPostalCode) {
        if (rawPostalCode == null || rawPostalCode.isBlank()) {
            return null;
        }

        String digitsOnly = rawPostalCode.replaceAll("\\D", "");
        if (digitsOnly.length() != POSTAL_CODE_LENGTH) {
            log.warn("Team member base postal code validation failed: invalid digit count");
            throw new AppException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_POSTAL_CODE",
                    "Postal code must contain 8 digits."
            );
        }
        return digitsOnly;
    }

    private void validateCoordinatePair(BigDecimal latitude, BigDecimal longitude) {
        if ((latitude == null) != (longitude == null)) {
            log.warn("Team member base coordinate validation failed: incomplete latitude/longitude pair");
            throw new AppException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_COORDINATES",
                    "Latitude and longitude must both be provided or both be omitted."
            );
        }
    }

    private Set<TeamPermission> toEnumSet(Set<TeamPermission> permissions) {
        if (permissions == null || permissions.isEmpty()) {
            return EnumSet.noneOf(TeamPermission.class);
        }
        return EnumSet.copyOf(permissions);
    }

    private String normalizeOptionalText(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}

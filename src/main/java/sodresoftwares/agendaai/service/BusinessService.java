package sodresoftwares.agendaai.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sodresoftwares.agendaai.dto.BusinessCreateDTO;
import sodresoftwares.agendaai.dto.BusinessResponseDTO;
import sodresoftwares.agendaai.dto.BusinessUpdateDTO;
import sodresoftwares.agendaai.infra.exception.AppException;
import sodresoftwares.agendaai.mapper.BusinessMapper;
import sodresoftwares.agendaai.model.business.BrazilianState;
import sodresoftwares.agendaai.model.business.Business;
import sodresoftwares.agendaai.model.user.User;
import sodresoftwares.agendaai.repository.BusinessRepository;
import sodresoftwares.agendaai.repository.UserRepository;

import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.Locale;
import java.util.regex.Pattern;

@Service
@Slf4j
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BusinessService {

    private static final Pattern SLUG_PATTERN = Pattern.compile("^[a-z0-9]+(?:-[a-z0-9]+)*$");
    private static final int CPF_LENGTH = 11;
    private static final int CNPJ_LENGTH = 14;
    private static final int POSTAL_CODE_LENGTH = 8;

    private final BusinessRepository businessRepository;
    private final UserRepository userRepository;
    private final BusinessMapper businessMapper;

    @Transactional
    public BusinessResponseDTO createMyBusiness(String userId, BusinessCreateDTO data) {
        User owner = userRepository.findByIdAndIsActiveTrueAndDeletedAtIsNull(userId)
                .orElseThrow(() -> {
                    log.warn("Business creation failed: active user not found");
                    return new AppException(
                            HttpStatus.NOT_FOUND,
                            "USER_NOT_FOUND",
                            "User not found."
                    );
                });

        if (businessRepository.existsByOwnerId(userId)) {
            log.warn("Business creation blocked: professional already has a business");
            throw new AppException(
                    HttpStatus.CONFLICT,
                    "BUSINESS_ALREADY_EXISTS",
                    "You already have a registered business."
            );
        }

        String normalizedSlug = normalizeAndValidateSlug(data.slug());
        if (businessRepository.existsBySlug(normalizedSlug)) {
            log.warn("Business creation blocked: slug already exists");
            throw new AppException(
                    HttpStatus.CONFLICT,
                    "BUSINESS_SLUG_ALREADY_EXISTS",
                    "This business slug is already in use."
            );
        }

        validateCoordinatePair(data.latitude(), data.longitude());

        String normalizedCpfCnpj = normalizeAndValidateCpfCnpj(data.cpfCnpj());
        String normalizedPostalCode = normalizeAndValidatePostalCode(data.postalCode());
        BrazilianState normalizedState = normalizeAndValidateState(data.state());
        String resolvedTimezone = resolveTimezone(data.timezone());

        Business business = Business.builder()
                .owner(owner)
                .name(data.name().trim())
                .slug(normalizedSlug)
                .cpfCnpj(normalizedCpfCnpj)
                .postalCode(normalizedPostalCode)
                .city(normalizeCity(data.city()))
                .state(normalizedState)
                .latitude(data.latitude())
                .longitude(data.longitude())
                .serviceRadiusKm(data.serviceRadiusKm())
                .timezone(resolvedTimezone)
                .visitDurationMinutes(data.visitDurationMinutes() != null
                        ? data.visitDurationMinutes()
                        : Business.DEFAULT_VISIT_DURATION_MINUTES)
                .reservationHoldMinutes(data.reservationHoldMinutes() != null
                        ? data.reservationHoldMinutes()
                        : Business.DEFAULT_RESERVATION_HOLD_MINUTES)
                .bufferMinutes(data.bufferMinutes() != null
                        ? data.bufferMinutes()
                        : Business.DEFAULT_BUFFER_MINUTES)
                .warrantyDefaultDays(data.warrantyDefaultDays() != null
                        ? data.warrantyDefaultDays()
                        : Business.DEFAULT_WARRANTY_DAYS)
                .warrantyTerms(normalizeOptionalText(data.warrantyTerms()))
                .isActive(true)
                .build();

        Business savedBusiness = businessRepository.save(business);
        log.info("Created business id={} with slug={}", savedBusiness.getId(), savedBusiness.getSlug());

        return businessMapper.toResponseDTO(savedBusiness);
    }

    public BusinessResponseDTO getMyBusiness(String userId) {
        Business business = businessRepository.findByOwnerIdAndIsActiveTrue(userId)
                .orElseThrow(() -> {
                    log.warn("Active business not found for authenticated professional");
                    return new AppException(
                            HttpStatus.NOT_FOUND,
                            "BUSINESS_NOT_FOUND",
                            "Business not found."
                    );
                });

        return businessMapper.toResponseDTO(business);
    }

    @Transactional
    public BusinessResponseDTO updateMyBusiness(String userId, BusinessUpdateDTO data) {
        validateCoordinatePair(data.latitude(), data.longitude());

        Business business = businessRepository.findByOwnerIdAndIsActiveTrueForUpdate(userId)
                .orElseThrow(() -> {
                    log.warn("Business update failed: active business not found");
                    return new AppException(
                            HttpStatus.NOT_FOUND,
                            "BUSINESS_NOT_FOUND",
                            "Business not found."
                    );
                });

        if (data.name() != null) {
            if (data.name().isBlank()) {
                log.warn("Business update rejected: blank name");
                throw new AppException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_BUSINESS_NAME",
                        "Business name must not be blank."
                );
            }
            business.setName(data.name().trim());
        }

        if (data.slug() != null) {
            String normalizedSlug = normalizeAndValidateSlug(data.slug());
            if (!normalizedSlug.equals(business.getSlug())
                    && businessRepository.existsBySlugAndIdNot(normalizedSlug, business.getId())) {
                log.warn("Business update blocked: slug already exists");
                throw new AppException(
                        HttpStatus.CONFLICT,
                        "BUSINESS_SLUG_ALREADY_EXISTS",
                        "This business slug is already in use."
                );
            }
            business.setSlug(normalizedSlug);
        }

        if (data.postalCode() != null) {
            business.setPostalCode(normalizeAndValidatePostalCode(data.postalCode()));
        }

        if (data.city() != null) {
            if (data.city().isBlank()) {
                log.warn("Business update rejected: blank city");
                throw new AppException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_CITY",
                        "City must not be blank."
                );
            }
            business.setCity(normalizeCity(data.city()));
        }

        if (data.state() != null) {
            business.setState(normalizeAndValidateState(data.state()));
        }

        if (data.latitude() != null && data.longitude() != null) {
            business.setLatitude(data.latitude());
            business.setLongitude(data.longitude());
        }

        if (data.serviceRadiusKm() != null) {
            business.setServiceRadiusKm(data.serviceRadiusKm());
        }

        if (data.timezone() != null) {
            business.setTimezone(validateTimezone(data.timezone()));
        }

        if (data.visitDurationMinutes() != null) {
            business.setVisitDurationMinutes(data.visitDurationMinutes());
        }

        if (data.reservationHoldMinutes() != null) {
            business.setReservationHoldMinutes(data.reservationHoldMinutes());
        }

        if (data.bufferMinutes() != null) {
            business.setBufferMinutes(data.bufferMinutes());
        }

        if (data.warrantyDefaultDays() != null) {
            business.setWarrantyDefaultDays(data.warrantyDefaultDays());
        }

        if (data.warrantyTerms() != null) {
            business.setWarrantyTerms(normalizeOptionalText(data.warrantyTerms()));
        }

        Business updatedBusiness = businessRepository.save(business);
        log.info("Updated business id={}", updatedBusiness.getId());

        return businessMapper.toResponseDTO(updatedBusiness);
    }

    private String normalizeAndValidateSlug(String rawSlug) {
        if (rawSlug == null || rawSlug.isBlank()) {
            log.warn("Business slug validation failed: blank slug");
            throw new AppException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_BUSINESS_SLUG",
                    "Business slug must not be blank."
            );
        }

        String normalized = rawSlug.trim().toLowerCase(Locale.ROOT);
        if (!SLUG_PATTERN.matcher(normalized).matches()) {
            log.warn("Business slug validation failed: invalid format");
            throw new AppException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_BUSINESS_SLUG",
                    "Business slug must contain only lowercase letters, numbers and hyphens."
            );
        }
        return normalized;
    }

    private String normalizeAndValidateCpfCnpj(String rawCpfCnpj) {
        if (rawCpfCnpj == null || rawCpfCnpj.isBlank()) {
            log.warn("Business CPF/CNPJ validation failed: blank document");
            throw new AppException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_CPF_CNPJ",
                    "CPF/CNPJ must contain 11 or 14 digits."
            );
        }

        String digitsOnly = rawCpfCnpj.replaceAll("\\D", "");
        if (digitsOnly.length() != CPF_LENGTH && digitsOnly.length() != CNPJ_LENGTH) {
            log.warn("Business CPF/CNPJ validation failed: invalid digit count");
            throw new AppException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_CPF_CNPJ",
                    "CPF/CNPJ must contain 11 or 14 digits."
            );
        }
        return digitsOnly;
    }

    private String normalizeAndValidatePostalCode(String rawPostalCode) {
        if (rawPostalCode == null || rawPostalCode.isBlank()) {
            return null;
        }

        String digitsOnly = rawPostalCode.replaceAll("\\D", "");
        if (digitsOnly.length() != POSTAL_CODE_LENGTH) {
            log.warn("Business postal code validation failed: invalid digit count");
            throw new AppException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_POSTAL_CODE",
                    "Postal code must contain 8 digits."
            );
        }
        return digitsOnly;
    }

    private BrazilianState normalizeAndValidateState(String rawState) {
        return BrazilianState.fromCode(rawState)
                .orElseThrow(() -> {
                    log.warn("Business state validation failed: invalid UF");
                    return new AppException(
                            HttpStatus.BAD_REQUEST,
                            "INVALID_STATE",
                            "State must be a valid Brazilian UF code."
                    );
                });
    }

    private String normalizeCity(String rawCity) {
        return rawCity.trim().replaceAll("\\s+", " ");
    }

    private void validateCoordinatePair(BigDecimal latitude, BigDecimal longitude) {
        if ((latitude == null) != (longitude == null)) {
            log.warn("Business coordinate validation failed: incomplete latitude/longitude pair");
            throw new AppException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_COORDINATES",
                    "Latitude and longitude must both be provided or both be omitted."
            );
        }
    }

    private String resolveTimezone(String rawTimezone) {
        if (rawTimezone == null || rawTimezone.isBlank()) {
            return Business.DEFAULT_TIMEZONE;
        }
        return validateTimezone(rawTimezone);
    }

    private String validateTimezone(String rawTimezone) {
        String trimmed = rawTimezone.trim();
        if (trimmed.isEmpty()) {
            log.warn("Business timezone validation failed: blank timezone");
            throw new AppException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_TIMEZONE",
                    "Invalid timezone identifier."
            );
        }
        try {
            ZoneId.of(trimmed);
            return trimmed;
        } catch (DateTimeException ex) {
            log.warn("Business timezone validation failed: unknown timezone");
            throw new AppException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_TIMEZONE",
                    "Invalid timezone identifier."
            );
        }
    }

    private String normalizeOptionalText(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}

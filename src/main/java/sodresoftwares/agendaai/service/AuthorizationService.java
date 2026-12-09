package sodresoftwares.agendaai.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sodresoftwares.agendaai.repository.UserRepository;

import java.util.Locale;

@Service
@Slf4j
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AuthorizationService implements UserDetailsService {

    private final UserRepository userRepository;

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        if (username == null || username.isBlank()) {
            log.warn("User not found during authentication lookup: blank username");
            throw new UsernameNotFoundException("User not found");
        }

        String normalizedUsername = username.trim().toLowerCase(Locale.ROOT);
        return userRepository.findByLogin(normalizedUsername)
                .orElseThrow(() -> {
                    log.warn("User not found during authentication lookup");
                    return new UsernameNotFoundException("User not found");
                });
    }
}

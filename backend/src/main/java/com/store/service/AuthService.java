package com.store.service;

import com.store.config.JwtUtil;
import com.store.dto.LoginRequest;
import com.store.dto.LoginResponse;
import com.store.entity.User;
import com.store.repository.UserRepository;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;

    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder,
                       JwtUtil jwtUtil) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtUtil = jwtUtil;
    }

    @Transactional(noRollbackFor = {BadCredentialsException.class, LockedException.class})
    public LoginResponse login(LoginRequest request) {
        String employeeId = request.getEmployeeId();
        if (employeeId == null || employeeId.trim().isEmpty()) {
            throw new BadCredentialsException("Invalid Employee or Admin ID");
        }

        Optional<User> optionalUser = userRepository.findByEmployeeId(employeeId.trim());
        if (!optionalUser.isPresent()) {
            throw new BadCredentialsException("Invalid Employee or Admin ID");
        }

        User user = optionalUser.get();
        LocalDateTime now = LocalDateTime.now();

        // Check lock status
        if (user.getLockUntil() != null) {
            if (user.getLockUntil().isAfter(now)) {
                throw new LockedException("Account is locked due to 5 failed login attempts. Please try again after 15 minutes.");
            } else {
                // Lock period expired
                user.setLockUntil(null);
                user.setFailedAttempts(0);
                userRepository.save(user);
            }
        }

        // Verify password only if provided (supports ID-only login)
        if (request.getPassword() != null && !request.getPassword().trim().isEmpty()) {
            if (!passwordEncoder.matches(request.getPassword(), user.getPassword())) {
                int newAttempts = user.getFailedAttempts() + 1;
                user.setFailedAttempts(newAttempts);
                if (newAttempts >= 5) {
                    user.setLockUntil(now.plusMinutes(15));
                    userRepository.save(user);
                    throw new LockedException("Account is locked for 15 minutes after 5 failed login attempts.");
                }
                userRepository.save(user);
                throw new BadCredentialsException("Invalid employee ID or password");
            }
        }

        // Reset failed attempts on success
        if (user.getFailedAttempts() > 0 || user.getLockUntil() != null) {
            user.setFailedAttempts(0);
            user.setLockUntil(null);
            userRepository.save(user);
        }

        String token = jwtUtil.generateToken(user.getEmployeeId(), user.getName(), user.getRole());

        return LoginResponse.builder()
                .token(token)
                .employeeId(user.getEmployeeId())
                .name(user.getName())
                .role(user.getRole())
                .build();
    }
}

package com.store.service;

import com.store.dto.LoginRequest;
import com.store.dto.LoginResponse;
import com.store.entity.User;
import com.store.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = "app.groq.api-key=")
class AuthServiceTest {

    @Autowired
    private AuthService authService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void setUp() {
        // Staff 1509: Selvi
        Optional<User> u1509 = userRepository.findByEmployeeId("1509");
        if (u1509.isPresent()) {
            User u = u1509.get();
            u.setFailedAttempts(0);
            u.setLockUntil(null);
            u.setRole("STAFF");
            u.setPassword(passwordEncoder.encode("Selvi@1509"));
            userRepository.save(u);
        } else {
            userRepository.save(User.builder()
                    .employeeId("1509")
                    .name("Selvi")
                    .password(passwordEncoder.encode("Selvi@1509"))
                    .role("STAFF")
                    .failedAttempts(0)
                    .build());
        }

        // Staff 5780: Santhosh
        Optional<User> u5780 = userRepository.findByEmployeeId("5780");
        if (u5780.isPresent()) {
            User u = u5780.get();
            u.setFailedAttempts(0);
            u.setLockUntil(null);
            u.setRole("STAFF");
            u.setPassword(passwordEncoder.encode("Santhosh@5780"));
            userRepository.save(u);
        } else {
            userRepository.save(User.builder()
                    .employeeId("5780")
                    .name("Santhosh")
                    .password(passwordEncoder.encode("Santhosh@5780"))
                    .role("STAFF")
                    .failedAttempts(0)
                    .build());
        }

        // Unique Admin: Admin@5780
        Optional<User> uAdmin = userRepository.findByEmployeeId("Admin@5780");
        if (uAdmin.isPresent()) {
            User u = uAdmin.get();
            u.setFailedAttempts(0);
            u.setLockUntil(null);
            u.setRole("ADMIN");
            u.setPassword(passwordEncoder.encode("Admin@5780"));
            userRepository.save(u);
        } else {
            userRepository.save(User.builder()
                    .employeeId("Admin@5780")
                    .name("Admin")
                    .password(passwordEncoder.encode("Admin@5780"))
                    .role("ADMIN")
                    .failedAttempts(0)
                    .build());
        }
    }

    @Test
    void loginStaffWithValidCredentials_Succeeds_ReturnsStaffRole() {
        LoginRequest request = new LoginRequest("5780", "Santhosh@5780");
        LoginResponse response = authService.login(request);

        assertNotNull(response);
        assertEquals("5780", response.getEmployeeId());
        assertEquals("Santhosh", response.getName());
        assertEquals("STAFF", response.getRole());
        assertNotNull(response.getToken());
    }

    @Test
    void loginStaffWithIdOnly_Succeeds() {
        LoginRequest request = new LoginRequest("1509");
        LoginResponse response = authService.login(request);

        assertNotNull(response);
        assertEquals("1509", response.getEmployeeId());
        assertEquals("Selvi", response.getName());
        assertEquals("STAFF", response.getRole());
        assertNotNull(response.getToken());
    }

    @Test
    void loginAdminWithIdOnly_Succeeds() {
        LoginRequest request = new LoginRequest("Admin@5780");
        LoginResponse response = authService.login(request);

        assertNotNull(response);
        assertEquals("Admin@5780", response.getEmployeeId());
        assertEquals("Admin", response.getName());
        assertEquals("ADMIN", response.getRole());
        assertNotNull(response.getToken());
    }

    @Test
    void loginAdminWithValidCredentials_Succeeds_ReturnsAdminRole() {
        LoginRequest request = new LoginRequest("Admin@5780", "Admin@5780");
        LoginResponse response = authService.login(request);

        assertNotNull(response);
        assertEquals("Admin@5780", response.getEmployeeId());
        assertEquals("Admin", response.getName());
        assertEquals("ADMIN", response.getRole());
        assertNotNull(response.getToken());
    }

    @Test
    void loginWithInvalidPassword_Fails_IncrementsFailedAttempts() {
        LoginRequest request = new LoginRequest("1509", "WrongPassword");

        assertThrows(BadCredentialsException.class, () -> authService.login(request));

        User user = userRepository.findByEmployeeId("1509").orElseThrow();
        assertEquals(1, user.getFailedAttempts());
        assertNull(user.getLockUntil());
    }

    @Test
    void fiveConsecutiveFailedAttempts_LocksAccountFor15Minutes() {
        LoginRequest badRequest = new LoginRequest("Admin@5780", "WrongPassword");

        for (int i = 1; i <= 4; i++) {
            assertThrows(BadCredentialsException.class, () -> authService.login(badRequest));
            User u = userRepository.findByEmployeeId("Admin@5780").orElseThrow();
            assertEquals(i, u.getFailedAttempts());
            assertNull(u.getLockUntil());
        }

        // 5th attempt locks the account
        assertThrows(LockedException.class, () -> authService.login(badRequest));

        User lockedUser = userRepository.findByEmployeeId("Admin@5780").orElseThrow();
        assertEquals(5, lockedUser.getFailedAttempts());
        assertNotNull(lockedUser.getLockUntil());
        assertTrue(lockedUser.getLockUntil().isAfter(LocalDateTime.now().plusMinutes(14)));

        // Subsequent attempt while locked also throws LockedException
        assertThrows(LockedException.class, () -> authService.login(badRequest));
    }

    @Test
    void successfulLogin_ResetsFailedAttempts() {
        LoginRequest badRequest = new LoginRequest("1509", "WrongPassword");
        assertThrows(BadCredentialsException.class, () -> authService.login(badRequest));
        assertThrows(BadCredentialsException.class, () -> authService.login(badRequest));

        User userAfterFails = userRepository.findByEmployeeId("1509").orElseThrow();
        assertEquals(2, userAfterFails.getFailedAttempts());

        LoginRequest goodRequest = new LoginRequest("1509", "Selvi@1509");
        LoginResponse response = authService.login(goodRequest);

        assertNotNull(response);
        User userAfterSuccess = userRepository.findByEmployeeId("1509").orElseThrow();
        assertEquals(0, userAfterSuccess.getFailedAttempts());
        assertNull(userAfterSuccess.getLockUntil());
    }

    @Test
    void loginWithNonExistentEmployeeId_ThrowsBadCredentialsException() {
        LoginRequest request = new LoginRequest("9999", "AnyPassword");
        assertThrows(BadCredentialsException.class, () -> authService.login(request));
    }
}

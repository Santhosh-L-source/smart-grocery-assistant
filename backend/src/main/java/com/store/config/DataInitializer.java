package com.store.config;

import com.store.entity.User;
import com.store.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Component
public class DataInitializer implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final javax.sql.DataSource dataSource;

    @Value("${SEED_PASSWORD_1509:}")
    private String seedPassword1509;

    @Value("${SEED_PASSWORD_5780:}")
    private String seedPassword5780;

    @Value("${SEED_PASSWORD_7372:}")
    private String seedPassword7372;

    @Value("${SEED_PASSWORD_ADMIN_5780:${SEED_PASSWORD_ADMIN:}}")
    private String seedPasswordAdmin;

    public DataInitializer(UserRepository userRepository, PasswordEncoder passwordEncoder,
                           javax.sql.DataSource dataSource) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.dataSource = dataSource;
    }

    @Override
    public void run(String... args) {
        ensureSchemaUpgrades();

        // Staff members
        seedUser("1509", "Selvi", "STAFF", seedPassword1509, "SEED_PASSWORD_1509");
        seedUser("5780", "Santhosh", "STAFF", seedPassword5780, "SEED_PASSWORD_5780");
        seedUser("7372", "Loganathan", "STAFF", seedPassword7372, "SEED_PASSWORD_7372");

        // Unique Admin
        seedUser("Admin@5780", "Admin", "ADMIN", seedPasswordAdmin, "SEED_PASSWORD_ADMIN_5780");

        // Ensure Santhosh (5780) is role STAFF if previously set to ADMIN
        Optional<User> u5780 = userRepository.findByEmployeeId("5780");
        if (u5780.isPresent()) {
            User user = u5780.get();
            if (!"STAFF".equals(user.getRole())) {
                user.setRole("STAFF");
                userRepository.save(user);
                log.info("Updated user Santhosh (5780) role to STAFF");
            }
        }
    }

    private void seedUser(String employeeId, String name, String role, String configPassword, String envKey) {
        if (!userRepository.existsByEmployeeId(employeeId)) {
            String rawPassword = resolvePassword(configPassword, envKey);
            if (rawPassword == null || rawPassword.trim().isEmpty()) {
                rawPassword = System.getenv(envKey);
            }
            if (rawPassword == null || rawPassword.trim().isEmpty() && "SEED_PASSWORD_ADMIN_5780".equals(envKey)) {
                rawPassword = System.getenv("SEED_PASSWORD_ADMIN");
            }
            if (rawPassword == null || rawPassword.trim().isEmpty()) {
                rawPassword = System.getProperty(envKey);
            }
            if (rawPassword == null || rawPassword.trim().isEmpty()) {
                rawPassword = name + "@" + employeeId;
            }

            User user = User.builder()
                    .employeeId(employeeId)
                    .name(name)
                    .password(passwordEncoder.encode(rawPassword))
                    .role(role)
                    .failedAttempts(0)
                    .build();
            userRepository.save(user);
            log.info("Seeded user {} (ID: {}) with role {}", name, employeeId, role);
        }
    }

    private String resolvePassword(String configPassword, String envKey) {
        if (configPassword != null && !configPassword.trim().isEmpty()) {
            return configPassword;
        }
        String env = System.getenv(envKey);
        if (env != null && !env.trim().isEmpty()) {
            return env;
        }
        return System.getProperty(envKey);
    }

    private void ensureSchemaUpgrades() {
        try (java.sql.Connection conn = dataSource.getConnection()) {
            java.sql.DatabaseMetaData meta = conn.getMetaData();
            boolean hasUsername = false;
            boolean hasEmployeeId = false;

            String[] tableVariants = new String[]{"users", "USERS"};
            for (String tbl : tableVariants) {
                try (java.sql.ResultSet rs = meta.getColumns(null, null, tbl, null)) {
                    while (rs.next()) {
                        String col = rs.getString("COLUMN_NAME");
                        if ("username".equalsIgnoreCase(col)) {
                            hasUsername = true;
                        } else if ("employee_id".equalsIgnoreCase(col)) {
                            hasEmployeeId = true;
                        }
                    }
                }
            }

            try (java.sql.Statement stmt = conn.createStatement()) {
                if (hasUsername && !hasEmployeeId) {
                    try {
                        stmt.execute("ALTER TABLE users RENAME COLUMN username TO employee_id");
                        log.info("Renamed column users.username to employee_id");
                    } catch (Exception e) {
                        log.warn("Rename column failed, attempting add column: {}", e.getMessage());
                        try {
                            stmt.execute("ALTER TABLE users ADD COLUMN employee_id VARCHAR(30)");
                        } catch (Exception ignored) {}
                    }
                } else if (!hasEmployeeId) {
                    try {
                        stmt.execute("ALTER TABLE users ADD COLUMN employee_id VARCHAR(30)");
                        log.info("Added column users.employee_id");
                    } catch (Exception ignored) {}
                }

                try {
                    stmt.execute("ALTER TABLE users ADD COLUMN IF NOT EXISTS name VARCHAR(255)");
                } catch (Exception ignored) {}

                try {
                    stmt.execute("ALTER TABLE users ADD COLUMN IF NOT EXISTS failed_attempts INT DEFAULT 0");
                } catch (Exception ignored) {}

                try {
                    stmt.execute("ALTER TABLE users ADD COLUMN IF NOT EXISTS lock_until TIMESTAMP");
                } catch (Exception ignored) {}

                try {
                    stmt.execute("UPDATE users SET name = employee_id WHERE name IS NULL");
                } catch (Exception ignored) {}

                try {
                    stmt.execute("ALTER TABLE sales ADD COLUMN IF NOT EXISTS created_by VARCHAR(255)");
                } catch (Exception ignored) {}

                try {
                    stmt.execute("ALTER TABLE price_history ADD COLUMN IF NOT EXISTS created_by VARCHAR(255)");
                } catch (Exception ignored) {}

                try {
                    stmt.execute("ALTER TABLE stock_movements ADD COLUMN IF NOT EXISTS created_by VARCHAR(255)");
                } catch (Exception ignored) {}

                try {
                    stmt.execute("ALTER TABLE products ADD COLUMN IF NOT EXISTS image_url TEXT");
                } catch (Exception ignored) {}

                try {
                    stmt.execute("CREATE TABLE IF NOT EXISTS product_images (" +
                            "id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY, " +
                            "product_id BIGINT NOT NULL, " +
                            "image_path VARCHAR(500) NOT NULL, " +
                            "embedding TEXT NOT NULL, " +
                            "is_primary BOOLEAN DEFAULT FALSE, " +
                            "created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP" +
                            ")");
                } catch (Exception ignored) {}
            }
        } catch (Exception e) {
            log.warn("Schema auto-upgrade notice: {}", e.getMessage());
        }
    }
}

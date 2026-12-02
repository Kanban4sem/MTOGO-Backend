package mtogo.feature.user;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import mtogo.testsupport.SharedDatabase;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

@SpringJUnitConfig(LinkDeliveryAgentApplicationsToCustomersTest.DatabaseConfig.class)
@SharedDatabase
class LinkDeliveryAgentApplicationsToCustomersTest
{
    @Autowired
    DriverManagerDataSource dataSource;

    @Test
    @DisplayName("Upgrade from V14 - preserves accounts, pending credentials and past decisions without inferring ownership")
    void preservesLegacyRecords()
    {
        Flyway.configure().dataSource(dataSource).target("14").load().migrate();
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        jdbc.update("INSERT INTO user_profiles (first_name, last_name) VALUES ('Existing', 'Customer')");
        jdbc.update("""
                INSERT INTO users (email, password_hash, role_id, profile_id, session_version)
                SELECT 'customer@example.test', 'customer-hash', roles.id, user_profiles.id, 4
                FROM roles CROSS JOIN user_profiles WHERE roles.name = 'CUSTOMER'
                """);
        jdbc.update(
                """
                        INSERT INTO delivery_agent_applications (email, first_name, last_name, phone_number, password_hash, status)
                        VALUES ('customer@example.test', 'Pending', 'Applicant', '12345678', 'pending-hash', 'PENDING'),
                               ('approved@example.test', 'Approved', 'Applicant', '12345678', NULL, 'APPROVED'),
                               ('rejected@example.test', 'Rejected', 'Applicant', '12345678', NULL, 'REJECTED')
                        """);
        List<Map<String, Object>> accounts = jdbc.queryForList("SELECT * FROM users ORDER BY id");
        List<Map<String, Object>> applications = legacyApplications(jdbc);

        Flyway.configure().dataSource(dataSource).load().migrate();

        assertEquals(accounts, jdbc.queryForList("""
                SELECT id, email, password_hash, role_id, profile_id, restaurant_id, session_version, is_active
                FROM users ORDER BY id
                """));
        assertEquals(applications, legacyApplications(jdbc));
        assertEquals(1,
                jdbc.queryForObject("SELECT count(*) FROM users WHERE NOT has_delivery_agent_role", Integer.class));
        assertEquals(3, jdbc.queryForObject("""
                SELECT count(*) FROM delivery_agent_applications
                WHERE customer_id IS NULL AND rejected_at IS NULL AND NOT is_notification_read
                """, Integer.class));
    }

    private static List<Map<String, Object>> legacyApplications(JdbcTemplate jdbc)
    {
        return jdbc.queryForList("""
                SELECT id, email, first_name, last_name, phone_number, password_hash, status
                FROM delivery_agent_applications ORDER BY id
                """);
    }

    @TestConfiguration
    static class DatabaseConfig
    {
        @Bean
        DriverManagerDataSource dataSource(@Value("${spring.datasource.url}") String url,
                @Value("${spring.datasource.username}") String user,
                @Value("${spring.datasource.password}") String password)
        {
            return new DriverManagerDataSource(url, user, password);
        }
    }
}

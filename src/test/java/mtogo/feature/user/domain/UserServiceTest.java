package mtogo.feature.user.domain;

import mtogo.testsupport.SharedDatabase;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import mtogo.exceptions.ApiException;
import mtogo.testsupport.FakeAddressRegister;
import mtogo.testsupport.BrokenRuleUtil;
import mtogo.exceptions.UnauthorizedException;
import mtogo.feature.user.presentation.dto.request.LoginUserDTO;
import mtogo.feature.user.presentation.dto.request.RegisterUserDTO;
import mtogo.feature.user.presentation.dto.response.AuthenticatedUserDTO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

@SpringBootTest
@SharedDatabase
class UserServiceTest
{
    @Autowired
    UserService users;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    PasswordEncoder passwords;
    @Autowired
    FakeAddressRegister register;

    @BeforeEach
    void cleanAccounts()
    {
        jdbc.update("DELETE FROM users");
        jdbc.update("DELETE FROM user_profiles");
        jdbc.update("DELETE FROM addresses");
        jdbc.update("DELETE FROM postal_codes");
    }

    @ParameterizedTest(name = "[{index}] {3}")
    @CsvFileSource(resources = "/testcases/user/user-service/register-profile.csv", numLinesToSkip = 1, nullValues = "NULL")
    @DisplayName("Register - persists a CUSTOMER with the complete profile and optional address")
    void registerProfile(String language, boolean hasAddress, String expected, String reason)
    {
        var request = registration("CUSTOMER@EXAMPLE.TEST", language, hasAddress, "Customer123!");
        var result = users.register(request);
        assertEquals("customer@example.test", result.email());
        assertEquals("CUSTOMER", result.role());
        assertEquals("Jonas", result.profile().firstName());
        assertEquals("Tester", result.profile().lastName());
        assertEquals(hasAddress ? "12345678" : null, result.profile().phoneNumber());
        assertEquals(language == null ? "da" : language, result.profile().preferredLanguage());
        assertEquals(result,
                users.authenticate(session(new LoginUserDTO(result.email(), request.password())).accessToken()));
        String hash = jdbc.queryForObject("SELECT password_hash FROM users WHERE id = ?", String.class, result.id());
        assertNotEquals(request.password(), hash);
        assertTrue(passwords.matches(request.password(), hash));
        assertEquals(Boolean.TRUE,
                jdbc.queryForObject("SELECT is_active FROM users WHERE id = ?", Boolean.class, result.id()));
        assertEquals(1L, jdbc.queryForObject("SELECT count(*) FROM user_profiles", Long.class));
        assertEquals(hasAddress ? 1L : 0L, jdbc.queryForObject("SELECT count(*) FROM addresses", Long.class));
        assertEquals(hasAddress ? 1L : 0L, jdbc.queryForObject("SELECT count(*) FROM postal_codes", Long.class));
        if (hasAddress)
        {
            assertEquals("1000", result.profile().address().postalCode());
            assertEquals("Copenhagen", result.profile().address().city());
            assertEquals("Denmark", result.profile().address().country());
            assertTrue(result.profile().address().isDefault());
        } else
        {
            assertNull(result.profile().address());
        }
    }

    @ParameterizedTest(name = "[{index}] {5}")
    @CsvFileSource(resources = "/testcases/user/user-service/register-postal-area.csv", numLinesToSkip = 1, nullValues = "NULL")
    @DisplayName("Register - checks the postal code of a postal area against the address register and stores Denmark")
    void registerChecksPostalArea(FakeAddressRegister.Answer answer, String postalArea, boolean duplicateEmail,
            String expected, String expectedField, String reason)
    {
        if (duplicateEmail)
        {
            users.register(registration("customer@example.test", null, false, "Customer123!"));
        }
        boolean hasPostalArea = postalArea.equals("COMPLETE");
        boolean isPartial = postalArea.equals("PARTIAL");
        var request = new RegisterUserDTO("Jonas", "Tester", "customer@example.test", "Customer123!", "Customer123!",
                null, null, hasPostalArea || isPartial ? " 2900 " : null, hasPostalArea ? " Hellerup C " : null,
                hasPostalArea ? " danmark " : null);
        register.answer(answer);

        if (expected.equals("ACCEPT"))
        {
            var address = users.register(request).profile().address();
            if (hasPostalArea)
            {
                List<String> expectedArea = List.of("2900", FakeAddressRegister.REGISTER_CITY, "Denmark");
                assertEquals(expectedArea, List.of(address.postalCode(), address.city(), address.country()));
                assertEquals(expectedArea,
                        List.of(jdbc.queryForMap("SELECT code, city, country FROM postal_codes").values().toArray()));
            } else
            {
                assertNull(address);
            }
        } else
        {
            ApiException exception = assertThrows(ApiException.class, () -> users.register(request));
            assertEquals(expected, exception.getClass().getSimpleName());
            assertEquals(expectedField == null ? List.of() : List.of(expectedField), BrokenRuleUtil.fields(exception));
            assertEquals(duplicateEmail ? 1L : 0L, jdbc.queryForObject("SELECT count(*) FROM users", Long.class));
            assertEquals(0L, jdbc.queryForObject("SELECT count(*) FROM postal_codes", Long.class));
        }
    }

    @ParameterizedTest(name = "[{index}] {3}")
    @CsvFileSource(resources = "/testcases/user/user-service/register-conflicts.csv", numLinesToSkip = 1)
    @DisplayName("Register - rejects mismatched passwords and normalized duplicate email without orphan data")
    void registerConflicts(boolean duplicate, boolean matching, String expected, String reason)
    {
        if (duplicate)
        {
            users.register(registration("customer@example.test", null, true, "Customer123!"));
        }
        var request = registration("CUSTOMER@EXAMPLE.TEST", null, true, matching ? "Customer123!" : "Different123!");
        ApiException exception = assertThrows(ApiException.class, () -> users.register(request));
        assertEquals(expected, exception.getClass().getSimpleName());
        long count = duplicate ? 1L : 0L;
        assertEquals(count, jdbc.queryForObject("SELECT count(*) FROM users", Long.class));
        assertEquals(count, jdbc.queryForObject("SELECT count(*) FROM user_profiles", Long.class));
        assertEquals(count, jdbc.queryForObject("SELECT count(*) FROM addresses", Long.class));
        assertEquals(count, jdbc.queryForObject("SELECT count(*) FROM postal_codes", Long.class));
    }

    @ParameterizedTest(name = "[{index}] {4}")
    @CsvFileSource(resources = "/testcases/user/user-service/login-credentials.csv", numLinesToSkip = 1)
    @DisplayName("Login - only correct credentials for an active known account issue a token")
    void loginCredentials(boolean exists, boolean active, boolean matching, String expected, String reason)
    {
        var account = users.register(registration("customer@example.test", null, false, "Customer123!"));
        jdbc.update("UPDATE users SET is_active = ? WHERE id = ?", active, account.id());
        var request = new LoginUserDTO(exists ? "CUSTOMER@EXAMPLE.TEST" : "unknown@example.test",
                matching ? "Customer123!" : "Different123!");
        if (expected.equals("ACCEPT"))
        {
            var authenticated = session(request);
            assertEquals("Bearer", authenticated.tokenType());
            assertEquals(account, authenticated.user());
            assertEquals(account, users.authenticate(authenticated.accessToken()));
        } else
        {
            var exception = assertThrows(UnauthorizedException.class, () -> users.login(request));
            assertEquals(expected, exception.getClass().getSimpleName());
            assertEquals("Invalid email or password", exception.getBody().getDetail());
        }
    }

    @ParameterizedTest(name = "[{index}] {3}")
    @CsvFileSource(resources = "/testcases/user/user-service/authenticate-account.csv", numLinesToSkip = 1)
    @DisplayName("Authenticate - tokens require a currently active account with the current session version")
    void authenticateAccount(String state, String role, String expected, String reason)
    {
        var account = users.register(registration("customer@example.test", null, false, "Customer123!"));
        String token = session(new LoginUserDTO(account.email(), "Customer123!")).accessToken();
        jdbc.update("UPDATE users SET role_id = (SELECT id FROM roles WHERE name = ?) WHERE id = ?", role,
                account.id());
        switch (state)
        {
            case "deleted" -> jdbc.update("DELETE FROM users WHERE id = ?", account.id());
            case "inactive" -> jdbc.update("UPDATE users SET is_active = false WHERE id = ?", account.id());
            default -> {
            }
        }
        if (expected.equals("ACCEPT"))
        {
            var result = users.authenticate(token);
            assertEquals(account.id(), result.id());
            assertEquals(role, result.role());
        } else
        {
            assertThrows(UnauthorizedException.class, () -> users.authenticate(token));
        }
    }

    @Test
    @DisplayName("Logout - revokes only the selected account and preserves another user's token")
    void logoutIsolation()
    {
        var first = users.register(registration("first@example.test", null, false, "Customer123!"));
        var second = users.register(registration("second@example.test", null, false, "Customer123!"));
        String firstToken = session(new LoginUserDTO(first.email(), "Customer123!")).accessToken();
        String secondToken = session(new LoginUserDTO(second.email(), "Customer123!")).accessToken();
        users.logout(first.id());
        assertThrows(UnauthorizedException.class, () -> users.authenticate(firstToken));
        assertEquals(second, users.authenticate(secondToken));
        assertEquals(1L, jdbc.queryForObject("SELECT session_version FROM users WHERE id = ?", Long.class, first.id()));
        assertEquals(0L,
                jdbc.queryForObject("SELECT session_version FROM users WHERE id = ?", Long.class, second.id()));
        String freshToken = session(new LoginUserDTO(first.email(), "Customer123!")).accessToken();
        assertEquals(first, users.authenticate(freshToken));
    }

    private AuthenticatedUserDTO session(LoginUserDTO request)
    {
        return assertInstanceOf(AuthenticatedUserDTO.class, users.login(request));
    }

    private static RegisterUserDTO registration(String email, String language, boolean hasAddress, String confirmation)
    {
        return new RegisterUserDTO("Jonas", "Tester", email, "Customer123!", confirmation,
                hasAddress ? "12345678" : null, language, hasAddress ? "1000" : null, hasAddress ? "Copenhagen" : null,
                hasAddress ? "Denmark" : null);
    }
}

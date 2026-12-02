package mtogo.feature.user.domain;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.Map;
import mtogo.exceptions.ApiException;
import mtogo.testsupport.FakeAddressRegister;
import mtogo.feature.address.presentation.dto.request.SaveDeliveryAddressDTO;
import mtogo.feature.address.presentation.dto.response.SavedDeliveryAddressDTO;
import mtogo.testsupport.BrokenRuleUtil;
import mtogo.testsupport.SharedDatabase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
@SharedDatabase
class CustomerDeliveryAddressServiceTest
{
    private static final SaveDeliveryAddressDTO ENTERED = new SaveDeliveryAddressDTO("Nørregade 10, 2. th", "1165",
            "Kbh K");

    @Autowired
    CustomerDeliveryAddressService addresses;
    @Autowired
    FakeAddressRegister register;
    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void cleanAccounts()
    {
        jdbc.update("DELETE FROM users");
        jdbc.update("DELETE FROM user_profiles");
        jdbc.update("DELETE FROM addresses");
        jdbc.update("DELETE FROM postal_codes");
    }

    @ParameterizedTest(name = "[{index}] {4}")
    @CsvFileSource(resources = "/testcases/user/customer-delivery-address-service/save-delivery-address-register.csv", numLinesToSkip = 1, nullValues = "NULL")
    @DisplayName("Save delivery address - checks a new or changed address against the address register before it is saved")
    void saveChecksAddressAgainstRegister(FakeAddressRegister.Answer answer, String operation, String expected,
            String expectedField, String reason)
    {
        long customerId = customer();
        Long savedId = operation.equals("UPDATE")
                ? addresses.create(customerId, new SaveDeliveryAddressDTO("Old Street 1", "2800", "Kongens Lyngby"))
                        .id()
                : null;
        register.answer(answer);

        if (expected.equals("ACCEPT"))
        {
            SavedDeliveryAddressDTO result = savedId == null
                    ? addresses.create(customerId, ENTERED)
                    : addresses.update(customerId, savedId, ENTERED);
            assertThat(result.street(), is("Nørregade 10, 2. th"));
            assertThat(result.city(), is(FakeAddressRegister.REGISTER_CITY));
            assertThat(storedAddresses(customerId),
                    contains(Map.of("street", "Nørregade 10, 2. th", "city", FakeAddressRegister.REGISTER_CITY)));
        } else
        {
            ApiException exception = assertThrows(ApiException.class, () -> {
                if (savedId == null)
                {
                    addresses.create(customerId, ENTERED);
                } else
                {
                    addresses.update(customerId, savedId, ENTERED);
                }
            });
            assertThat(exception.getClass().getSimpleName(), is(expected));
            assertThat(BrokenRuleUtil.fields(exception), contains(expectedField));
            assertThat(storedAddresses(customerId),
                    savedId == null ? empty() : contains(Map.of("street", "Old Street 1", "city", "Kongens Lyngby")));
        }
    }

    private long customer()
    {
        long profileId = jdbc.queryForObject(
                "INSERT INTO user_profiles (first_name, last_name) VALUES ('Address', 'Tester') RETURNING id",
                Long.class);
        return jdbc.queryForObject("""
                INSERT INTO users (email, password_hash, role_id, profile_id)
                VALUES ('customer@example.test', 'not-used', (SELECT id FROM roles WHERE name = 'CUSTOMER'), ?)
                RETURNING id
                """, Long.class, profileId);
    }

    private List<Map<String, Object>> storedAddresses(long customerId)
    {
        return jdbc.queryForList("""
                SELECT a.street, pc.city FROM users u JOIN addresses a ON a.saved_by_profile_id = u.profile_id
                JOIN postal_codes pc ON pc.id = a.postal_code_id WHERE u.id = ? ORDER BY a.id
                """, customerId);
    }
}

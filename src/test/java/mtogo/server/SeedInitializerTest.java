package mtogo.server;

import static io.restassured.RestAssured.given;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static mtogo.testsupport.CauseUtil.causeNames;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import mtogo.Main;
import mtogo.testsupport.SharedDatabase;
import mtogo.testsupport.SharedPostgres;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "app.seed.customer-password=Customer123!", "app.seed.restaurant-password=Restaurant123!",
        "app.seed.delivery-agent-password=Agent123!", "app.seed.admin-password=Admin123!"})
@SharedDatabase
class SeedInitializerTest
{
    private static final Map<String, String> SEED_PASSWORDS = Map.of("CUSTOMER", "Customer123!", "RESTAURANT",
            "Restaurant123!", "DELIVERY_AGENT", "Agent123!", "ADMIN", "Admin123!");

    @LocalServerPort
    int port;
    @Autowired
    JdbcTemplate jdbc;

    @Test
    @DisplayName("Startup - seeds the users of every role whose seed password is set")
    void startupSeedsTheUsers()
    {
        assertThat(jdbc.queryForList("SELECT email FROM users", String.class),
                containsInAnyOrder("customer@mtogo.example", "kebab@mtogo.example", "bakery@mtogo.example",
                        "agent@mtogo.example", "admin@mtogo.example"));
    }

    @Test
    @DisplayName("Startup - without the demo profile, seeds no demo data, even with every seed password set")
    void startupSeedsNoDemoDataWithoutTheDemoProfile()
    {
        assertThat(jdbc.queryForList("SELECT name FROM restaurants", String.class),
                containsInAnyOrder("MTOGO Kebab", "MTOGO Bakery"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM orders", Long.class), is(0L));
    }

    @ParameterizedTest(name = "[{index}] {3}")
    @CsvFileSource(resources = "/testcases/server/seed-initializer/login-seeded-users.csv", numLinesToSkip = 1)
    @DisplayName("Login - a seeded user logs in with their role's seed password and gets that role")
    void seededUserLogsIn(String email, String passwordRole, int expected, String reason)
    {
        assertLogin(port, email, passwordRole, expected);
    }

    @Test
    @DisplayName("Startup - seeds the users with the authentication flag off")
    void startupSeedsTheUsersWithAuthenticationOff()
    {
        try (ConfigurableApplicationContext context = start("test_user_seed_auth_off",
                "--app.seed.customer-password=Customer123!"))
        {
            JdbcTemplate startedJdbc = context.getBean(JdbcTemplate.class);
            assertThat(startedJdbc.queryForList("SELECT email FROM users", String.class),
                    contains("customer@mtogo.example"));
        }
    }

    @Test
    @DisplayName("Startup - an invalid seed password stops the backend")
    void invalidSeedPasswordStopsStartup()
    {
        Exception exception = assertThrows(Exception.class,
                () -> start("test_user_seed_invalid_password", "--app.seed.customer-password=short"));

        assertThat(causeNames(exception), hasItem("BadRequestException"));
    }

    // The startup with the demo profile, as on stage: the seeded users, then the
    // demo
    // data, with the real clock. The tests read what the startup seeded, as the
    // tests of the outer class do.
    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    @DisplayName("With the demo profile")
    class WithTheDemoProfile
    {
        ConfigurableApplicationContext demoBackend;
        int demoPort;

        @BeforeAll
        void startTheDemoBackend()
        {
            demoBackend = start("test_seed_initializer_demo", "--spring.profiles.active=demo",
                    "--app.seed.customer-password=Customer123!", "--app.seed.restaurant-password=Restaurant123!",
                    "--app.seed.delivery-agent-password=Agent123!", "--app.seed.admin-password=Admin123!");
            demoPort = demoBackend.getEnvironment().getRequiredProperty("local.server.port", Integer.class);
        }

        @AfterAll
        void stopTheDemoBackend()
        {
            demoBackend.close();
        }

        @ParameterizedTest(name = "[{index}] {3}")
        @CsvFileSource(resources = "/testcases/server/seed-initializer/login-demo-users.csv", numLinesToSkip = 1)
        @DisplayName("Login - a demo user logs in with their role's seed password and gets that role")
        void demoUserLogsIn(String email, String passwordRole, int expected, String reason)
        {
            assertLogin(demoPort, email, passwordRole, expected);
        }

        @Test
        @DisplayName("Dashboard - has every average time, open orders in each open status, and more orders in longer periods")
        void dashboardShowsTheDemoData()
        {
            String token = given().port(demoPort).contentType(ContentType.JSON)
                    .body(Map.of("email", "admin@mtogo.example", "password", "Admin123!")).post("/v1/users/login")
                    .then().statusCode(200).extract().path("accessToken");

            JsonPath year = dashboard(token, 365);
            assertThat(year.get("total.averageDeliveryTimeMinutes"), notNullValue());
            for (String step : List.of("acceptance", "preparation", "pickup", "transit"))
            {
                assertThat(step, year.get("total.averageStepMinutes." + step), notNullValue());
            }
            for (String status : List.of("PLACED", "ACCEPTED", "READY", "PICKED_UP"))
            {
                assertThat(status, year.getLong("total.openOrdersByStatus." + status), greaterThan(0L));
            }
            assertThat(year.getList("restaurants.name"), hasItems("MTOGO Pizza", "MTOGO Café", "MTOGO Salad"));
            assertThat(ordersPlaced(token, 1), lessThan(ordersPlaced(token, 7)));
            assertThat(ordersPlaced(token, 7), lessThan(ordersPlaced(token, 365)));
        }

        private JsonPath dashboard(String token, int days)
        {
            return given().port(demoPort).auth().oauth2(token).queryParam("days", days).get("/v1/admin/dashboard")
                    .then().statusCode(200).extract().jsonPath();
        }

        // Orders per 24 hours times the days is the number of orders placed in the
        // period, apart from rounding.
        private BigDecimal ordersPlaced(String token, int days)
        {
            BigDecimal ordersPer24Hours = new BigDecimal(dashboard(token, days).getString("total.ordersPer24Hours"));
            return ordersPer24Hours.multiply(BigDecimal.valueOf(days));
        }
    }

    private static void assertLogin(int port, String email, String passwordRole, int expected)
    {
        var response = given().port(port).contentType(ContentType.JSON)
                .body(Map.of("email", email, "password", SEED_PASSWORDS.get(passwordRole))).post("/v1/users/login")
                .then().statusCode(expected);
        if (expected == 200)
        {
            String token = response.extract().path("accessToken");
            given().port(port).auth().oauth2(token).get("/v1/users/me").then().statusCode(200)
                    .body("email", equalTo(email)).body("role", equalTo(passwordRole));
        }
    }

    // Starts a second backend on its own database, with the given arguments.
    private static ConfigurableApplicationContext start(String database, String... extraArguments)
    {
        List<String> arguments = new ArrayList<>();
        SharedPostgres.datasourceProperties(database).forEach(property -> arguments.add("--" + property));
        arguments.addAll(List.of(extraArguments));
        arguments.add("--server.port=0");
        arguments.add("--management.server.port=0");
        return new SpringApplicationBuilder(Main.class).run(arguments.toArray(String[]::new));
    }
}

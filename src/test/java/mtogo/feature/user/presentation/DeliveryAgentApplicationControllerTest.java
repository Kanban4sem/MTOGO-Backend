package mtogo.feature.user.presentation;

import static io.restassured.RestAssured.given;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.*;

import java.util.HashMap;
import java.util.Map;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import mtogo.testsupport.SharedDatabase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "app.seed.admin-password=TestPassword!", "app.seed.customer-password=TestPassword!",
        "app.seed.delivery-agent-password=TestPassword!", "app.seed.restaurant-password=TestPassword!"})
@SharedDatabase
class DeliveryAgentApplicationControllerTest
{
    private static final String PUBLIC_PATH = "/v1/delivery-agent-applications";
    private static final String ADMIN_PATH = "/v1/admin/delivery-agent-applications";
    private static final String APPLICANT_EMAIL = "applicant@example.test";
    private static final String ADMIN_EMAIL = "admin@mtogo.example";
    private static final String PASSWORD = "TestPassword!";

    @LocalServerPort
    int port;
    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void cleanApplications()
    {
        jdbc.update("DELETE FROM delivery_agent_applications");
        jdbc.update("DELETE FROM users WHERE email = ?", APPLICANT_EMAIL);
    }

    @ParameterizedTest(name = "[{index}] {2}")
    @CsvFileSource(resources = "/testcases/user/delivery-agent-application-controller/review-access.csv", numLinesToSkip = 1, nullValues = "NULL")
    @DisplayName("List and decide - only admins can review applications")
    void reviewAccess(String reviewerEmail, int expected, String reason)
    {
        String adminToken = token(ADMIN_EMAIL);
        long id = submitAndGetId(adminToken);

        asReviewer(reviewerEmail).get(ADMIN_PATH).then().statusCode(expected);
        decide(asReviewer(reviewerEmail), id, "REJECTED").then().statusCode(expected);
    }

    @ParameterizedTest(name = "[{index}] {4}")
    @CsvFileSource(resources = "/testcases/user/delivery-agent-application-controller/decide-lifecycle.csv", numLinesToSkip = 1)
    @DisplayName("Decide - only approval creates a login and only rejection permits another application")
    void decideLifecycle(String decision, int loginStatus, int resubmitStatus, String repeatedDecision, String reason)
    {
        String adminToken = token(ADMIN_EMAIL);
        long id = submitAndGetId(adminToken);
        login(APPLICANT_EMAIL).then().statusCode(401);

        decide(asToken(adminToken), id, decision).then().statusCode(200).body("status", is(decision)).body("$",
                not(hasKey("passwordHash")));
        decide(asToken(adminToken), id, repeatedDecision).then().statusCode(409);
        asToken(adminToken).get(ADMIN_PATH).then().statusCode(200).body("[0].status", is(decision));
        assertThat(jdbc.queryForObject("SELECT password_hash FROM delivery_agent_applications WHERE id = ?",
                String.class, id), nullValue());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE email = ?", Long.class, APPLICANT_EMAIL),
                is(loginStatus == 200 ? 1L : 0L));

        var result = login(APPLICANT_EMAIL).then().statusCode(loginStatus);
        if (loginStatus == 200)
        {
            result.body("user.role", is("DELIVERY_AGENT")).body("user.profile.firstName", is("Applicant"))
                    .body("user.profile.lastName", is("Example")).body("user.profile.phoneNumber", is("12345678"));
        }
        request().contentType(ContentType.JSON).body(application()).post(PUBLIC_PATH).then().statusCode(resubmitStatus);
    }

    @Test
    @DisplayName("Submit - a normalized email can have only one pending application")
    void submitDuplicate()
    {
        String adminToken = token(ADMIN_EMAIL);
        submitAndGetId(adminToken);
        var duplicate = application();
        duplicate.put("email", "APPLICANT@EXAMPLE.TEST");
        request().contentType(ContentType.JSON).body(duplicate).post(PUBLIC_PATH).then().statusCode(409);
        asToken(adminToken).get(ADMIN_PATH).then().statusCode(200).body("size()", is(1));
    }

    @Test
    @DisplayName("Submit - an email already used by an account is unavailable")
    void submitExistingAccount()
    {
        var application = application();
        application.put("email", "CUSTOMER@MTOGO.EXAMPLE");
        request().contentType(ContentType.JSON).body(application).post(PUBLIC_PATH).then().statusCode(409);
        login("customer@mtogo.example").then().statusCode(200).body("user.role", is("CUSTOMER"));
    }

    @Test
    @DisplayName("Approve - a customer registered after submission keeps their account and the application stays pending")
    void approveAfterCustomerRegistration()
    {
        String adminToken = token(ADMIN_EMAIL);
        long id = submitAndGetId(adminToken);
        request().contentType(ContentType.JSON).body(application()).post("/v1/users").then().statusCode(201);

        decide(asToken(adminToken), id, "APPROVED").then().statusCode(409);
        asToken(adminToken).get(ADMIN_PATH).then().statusCode(200).body("[0].status", is("PENDING"));
        login(APPLICANT_EMAIL).then().statusCode(200).body("user.role", is("CUSTOMER"));
        decide(asToken(adminToken), id, "REJECTED").then().statusCode(200).body("status", is("REJECTED"));
    }

    @ParameterizedTest(name = "[{index}] {3}")
    @CsvFileSource(resources = "/testcases/user/delivery-agent-application-controller/decide-input.csv", numLinesToSkip = 1, nullValues = "NULL")
    @DisplayName("Decide - validates the application ID and requested decision")
    void decideInput(String applicationId, String decision, int expected, String reason)
    {
        String adminToken = token(ADMIN_EMAIL);
        long id = submitAndGetId(adminToken);
        decide(asToken(adminToken), "EXISTING".equals(applicationId) ? id : applicationId, decision).then()
                .statusCode(expected);
        asToken(adminToken).get(ADMIN_PATH).then().statusCode(200).body("[0].status", is("PENDING"));
    }

    @ParameterizedTest(name = "[{index}] {3}")
    @CsvFileSource(resources = "/testcases/user/delivery-agent-application-controller/submit-fields.csv", numLinesToSkip = 1, nullValues = "NULL")
    @DisplayName("Submit - validates applicant details and credentials")
    void submitFields(String field, String value, int expected, String reason)
    {
        var body = application();
        String input = value;
        if (value != null && value.startsWith("LENGTH-"))
        {
            int length = Integer.parseInt(value.substring("LENGTH-".length()));
            input = "email".equals(field) ? emailOfLength(length) : "a".repeat(length);
        }
        if ("PASSWORD-73-BYTES".equals(value))
        {
            input = "æ".repeat(36) + "a";
        }
        if ("password".equals(field))
        {
            body.put("confirmPassword", input);
        }
        if ("confirmPassword".equals(field) && value != null && value.startsWith("LENGTH-"))
        {
            body.put("password", input);
        }
        body.put(field, input);
        request().contentType(ContentType.JSON).body(body).post(PUBLIC_PATH).then().statusCode(expected);
    }

    private long submitAndGetId(String adminToken)
    {
        request().contentType(ContentType.JSON).body(application()).post(PUBLIC_PATH).then().statusCode(201);
        Number id = asToken(adminToken).get(ADMIN_PATH).then().statusCode(200).body("size()", is(1))
                .body("[0].email", is(APPLICANT_EMAIL)).body("[0].status", is("PENDING"))
                .body("[0]", not(hasKey("password"))).body("[0]", not(hasKey("passwordHash"))).extract().path("[0].id");
        return id.longValue();
    }

    private Response decide(RequestSpecification reviewer, Object id, String decision)
    {
        Map<String, String> body = new HashMap<>();
        body.put("decision", decision);
        return reviewer.contentType(ContentType.JSON).body(body).patch(ADMIN_PATH + "/{id}", id);
    }

    private Response login(String email)
    {
        return request().contentType(ContentType.JSON).body(Map.of("email", email, "password", PASSWORD))
                .post("/v1/users/login");
    }

    private String token(String email)
    {
        return login(email).then().statusCode(200).extract().path("accessToken");
    }

    private RequestSpecification asReviewer(String email)
    {
        return email == null ? request() : asToken(token(email));
    }

    private RequestSpecification asToken(String token)
    {
        return request().auth().oauth2(token);
    }

    private RequestSpecification request()
    {
        return given().port(port);
    }

    private static Map<String, String> application()
    {
        return new HashMap<>(Map.of("email", APPLICANT_EMAIL, "firstName", " Applicant ", "lastName", " Example ",
                "phoneNumber", " 12345678 ", "password", PASSWORD, "confirmPassword", PASSWORD));
    }

    private static String emailOfLength(int length)
    {
        String prefix = "a".repeat(64) + "@" + "b".repeat(63) + "." + "c".repeat(63) + ".";
        String suffix = ".test";
        return prefix + "d".repeat(length - prefix.length() - suffix.length()) + suffix;
    }
}

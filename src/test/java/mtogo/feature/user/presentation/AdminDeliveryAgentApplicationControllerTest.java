package mtogo.feature.user.presentation;

import static io.restassured.RestAssured.given;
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
import org.springframework.security.crypto.password.PasswordEncoder;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "app.seed.admin-password=TestPassword!", "app.seed.customer-password=TestPassword!",
        "app.seed.delivery-agent-password=TestPassword!", "app.seed.restaurant-password=TestPassword!"})
@SharedDatabase
class AdminDeliveryAgentApplicationControllerTest
{
    private static final String PATH = "/v1/admin/delivery-agent-applications";
    private static final String ADMIN_EMAIL = "admin@mtogo.example";
    private static final String LEGACY_EMAIL = "applicant@example.test";
    private static final String PASSWORD = "TestPassword!";

    @LocalServerPort
    int port;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    PasswordEncoder passwords;

    @BeforeEach
    void cleanApplications()
    {
        jdbc.update("DELETE FROM delivery_agent_applications");
        jdbc.update("DELETE FROM users WHERE email = ?", LEGACY_EMAIL);
    }

    @ParameterizedTest(name = "[{index}] {2}")
    @CsvFileSource(resources = "/testcases/user/admin-delivery-agent-application-controller/review-access.csv", numLinesToSkip = 1, nullValues = "NULL")
    @DisplayName("List and decide - only admins can review applications, approve or reject them")
    void reviewAccess(String reviewerEmail, int expected, String reason)
    {
        long toApprove = legacyApplication(LEGACY_EMAIL);
        long toReject = legacyApplication("another-applicant@example.test");
        String reviewer = reviewerEmail == null ? null : token(reviewerEmail);
        as(reviewer).get(PATH).then().statusCode(expected);
        approve(reviewer, toApprove, "APPROVED").then().statusCode(expected);
        reject(reviewer, toReject).then().statusCode(expected);
    }

    @ParameterizedTest(name = "[{index}] {3}")
    @CsvFileSource(resources = "/testcases/user/admin-delivery-agent-application-controller/decide-input.csv", numLinesToSkip = 1, nullValues = "NULL")
    @DisplayName("Approve - validates the ID and allows only an approval decision")
    void approveInput(String applicationId, String decision, int expected, String reason)
    {
        String admin = token(ADMIN_EMAIL);
        long id = legacyApplication(LEGACY_EMAIL);
        approve(admin, "EXISTING".equals(applicationId) ? id : applicationId, decision).then().statusCode(expected);
        as(admin).get(PATH).then().statusCode(200).body("[0].status", is("PENDING"));
    }

    @Test
    @DisplayName("Legacy approval - creates an account using the original password and contact details")
    void approveLegacyApplication()
    {
        String admin = token(ADMIN_EMAIL);
        long id = legacyApplication(LEGACY_EMAIL);
        login(LEGACY_EMAIL).then().statusCode(401);
        as(admin).get(PATH).then().statusCode(200).body("[0].email", is(LEGACY_EMAIL)).body("[0].status", is("PENDING"))
                .body("[0].title", nullValue()).body("[0].description", nullValue())
                .body("[0].phoneNumber", is("12345678"));
        approve(admin, id, "APPROVED").then().statusCode(200).body("status", is("APPROVED")).body("$",
                not(hasKey("passwordHash")));
        login(LEGACY_EMAIL).then().statusCode(200).body("user.role", is("DELIVERY_AGENT"))
                .body("user.profile.firstName", is("Legacy")).body("user.profile.lastName", is("Applicant"))
                .body("user.profile.phoneNumber", is("12345678")).body("user.profile.preferredLanguage", is("da"));
    }

    @Test
    @DisplayName("Legacy conflict - an existing account keeps its role and receives no unverified notification")
    void legacyApplicationWithTakenEmail()
    {
        String email = "customer@mtogo.example";
        long id = legacyApplication(email);
        String admin = token(ADMIN_EMAIL);
        approve(admin, id, "APPROVED").then().statusCode(409);
        as(admin).get(PATH).then().statusCode(200).body("[0].status", is("PENDING"));
        login(email).then().statusCode(200).body("user.role", is("CUSTOMER"));

        reject(admin, id).then().statusCode(200).body("status", is("REJECTED")).body("rejectionReason",
                is("The application has outdated contact details"));
        reject(admin, id).then().statusCode(409);
        reject(admin, Long.MAX_VALUE).then().statusCode(404);
        String customer = token(email);
        String customerPath = "/v1/customer/delivery-agent-applications";
        as(customer).get(customerPath + "/latest").then().statusCode(204);
        as(customer).get(customerPath + "/notifications").then().statusCode(200).body("size()", is(0));
    }

    private long legacyApplication(String email)
    {
        return jdbc.queryForObject(
                """
                        INSERT INTO delivery_agent_applications (email, first_name, last_name, phone_number, password_hash, status)
                        VALUES (?, 'Legacy', 'Applicant', '12345678', ?, 'PENDING')
                        RETURNING id
                        """,
                Long.class, email, passwords.encode(PASSWORD));
    }

    private Response approve(String token, Object id, String decision)
    {
        Map<String, String> body = new HashMap<>();
        body.put("decision", decision);
        return as(token).body(body).patch(PATH + "/{id}", id);
    }

    private Response reject(String token, long id)
    {
        return as(token).body(Map.of("rejectionReason", "The application has outdated contact details"))
                .put(PATH + "/{id}/rejection", id);
    }

    private Response login(String email)
    {
        return as(null).body(Map.of("email", email, "password", PASSWORD)).post("/v1/users/login");
    }

    private String token(String email)
    {
        return login(email).then().statusCode(200).extract().path("accessToken");
    }

    private RequestSpecification as(String token)
    {
        var request = given().port(port).contentType(ContentType.JSON);
        return token == null ? request : request.auth().oauth2(token);
    }
}

package mtogo.feature.user.presentation;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.IntSupplier;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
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
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "app.seed.admin-password=TestPassword!", "app.seed.customer-password=TestPassword!",
        "app.seed.delivery-agent-password=TestPassword!", "app.seed.restaurant-password=TestPassword!"})
@SharedDatabase
class CustomerDeliveryAgentApplicationControllerTest
{
    private static final String CUSTOMER = "customer@mtogo.example";
    private static final String ADMIN = "admin@mtogo.example";
    private static final String OTHER = "other@example.test";
    private static final String PATH = "/v1/customer/delivery-agent-applications";
    private static final String ADMIN_PATH = "/v1/admin/delivery-agent-applications";
    private static final String NOTIFICATIONS = PATH + "/notifications";
    private static final String CUSTOMER_ORDERS = "/v1/customer/orders";
    private static final String AGENT_ORDERS = "/v1/delivery-agent/orders";
    private static final String SELECT_ROLE = "/v1/users/login/role";
    private static final String REASON = "Apply again with your availability";
    private static final String PASSWORD = "TestPassword!";

    @LocalServerPort
    int port;
    @Autowired
    JdbcTemplate jdbc;
    @Value("${app.jwt.secret}")
    String signingSecret;

    @BeforeEach
    void resetApplications()
    {
        jdbc.update("DELETE FROM delivery_agent_applications");
        jdbc.update("DELETE FROM order_status_changes");
        jdbc.update("DELETE FROM order_lines");
        jdbc.update("DELETE FROM orders");
        jdbc.update("DELETE FROM users WHERE email = ?", OTHER);
        jdbc.update("UPDATE users SET has_delivery_agent_role = false, session_version = 0 WHERE email = ?", CUSTOMER);
    }

    @Test
    @DisplayName("Submit - the signed-in customer owns the application and can retrieve it")
    void submitAndReadLatest()
    {
        String customer = token(CUSTOMER);
        as(customer).get(PATH + "/latest").then().statusCode(204);
        var profile = as(customer).get("/v1/users/me").then().statusCode(200).extract();
        String firstName = profile.path("profile.firstName");
        String lastName = profile.path("profile.lastName");
        int id = submit(customer).then().statusCode(201).body("email", is(CUSTOMER)).body("firstName", is(firstName))
                .body("lastName", is(lastName)).body("title", is("Bicycle courier"))
                .body("description", is("I can deliver on weekends")).body("status", is("PENDING"))
                .body("rejectionReason", nullValue()).extract().path("id");
        as(customer).get(PATH + "/latest").then().statusCode(200).body("id", is(id));
        submit(customer).then().statusCode(409).contentType("application/problem+json");
    }

    @ParameterizedTest(name = "[{index}] {5}")
    @CsvFileSource(resources = "/testcases/user/customer-delivery-agent-application-controller/access.csv", numLinesToSkip = 1, nullValues = "NULL")
    @DisplayName("Application access - only an active customer session can submit or read customer applications")
    void customerAccess(String email, int submitStatus, int latestStatus, int listStatus, int notificationStatus,
            String reason)
    {
        String customer = email == null ? null : token(email);
        as(customer).get(PATH + "/latest").then().statusCode(latestStatus);
        as(customer).get(NOTIFICATIONS).then().statusCode(listStatus);
        as(customer).get(NOTIFICATIONS + "/1").then().statusCode(notificationStatus);
        as(customer).put(NOTIFICATIONS + "/1/read").then().statusCode(notificationStatus);
        submit(customer).then().statusCode(submitStatus);
    }

    @ParameterizedTest(name = "[{index}] {4}")
    @CsvFileSource(resources = "/testcases/user/customer-delivery-agent-application-controller/text-fields.csv", numLinesToSkip = 1, nullValues = "NULL")
    @DisplayName("Application text - validates trimmed title, description and rejection reason")
    void textFields(String field, String value, int length, int expected, String reason)
    {
        String customer = token(CUSTOMER);
        String text = length > 0 ? " " + "x".repeat(length) + " " : value;
        if ("rejectionReason".equals(field))
        {
            long id = applicationId(customer);
            reject(token(ADMIN), id, text).then().statusCode(expected);
            if (expected == 400)
            {
                as(customer).get(PATH + "/latest").then().statusCode(200).body("status", is("PENDING"));
                as(customer).get(NOTIFICATIONS).then().statusCode(200).body("size()", is(0));
            }
            return;
        }
        Map<String, String> request = new HashMap<>(Map.of("title", "Courier", "description", "Available now"));
        request.put(field, text);
        as(customer).body(request).post(PATH).then().statusCode(expected);
    }

    @Test
    @DisplayName("Rejection - creates a private notification, supports reading it twice and allows a new application")
    void rejectionAndResubmission()
    {
        String customer = token(CUSTOMER);
        String admin = token(ADMIN);
        int orderNotification = readOrderNotification(customer);
        int first = applicationId(customer);
        reject(admin, first, " " + REASON + " ").then().statusCode(200).body("status", is("REJECTED"))
                .body("rejectionReason", is(REASON));
        as(customer).get(PATH + "/latest").then().statusCode(200).body("rejectionReason", is(REASON));
        var notification = as(customer).get(NOTIFICATIONS).then().statusCode(200).body("id", contains(first))
                .body("[0].applicationTitle", is("Bicycle courier")).body("[0].read", is(false))
                .body("[0]", not(hasKey("rejectionReason"))).extract();
        String changedAt = notification.path("[0].changedAt");
        assertEquals(changedAt, Instant.parse(changedAt).toString());

        String other = registerOther();
        as(other).get(PATH + "/latest").then().statusCode(204);
        as(other).get(NOTIFICATIONS).then().statusCode(200).body("size()", is(0));
        as(other).get(NOTIFICATIONS + "/{id}", first).then().statusCode(404);
        as(other).put(NOTIFICATIONS + "/{id}/read", first).then().statusCode(404);
        as(customer).get(NOTIFICATIONS + "/{id}", first).then().statusCode(200).body("rejectionReason", is(REASON))
                .body("read", is(false));
        as(customer).put(NOTIFICATIONS + "/{id}/read", first).then().statusCode(204);
        as(customer).put(NOTIFICATIONS + "/{id}/read", first).then().statusCode(204);
        as(customer).get(NOTIFICATIONS + "/{id}", first).then().statusCode(200).body("read", is(true));
        as(customer).get(CUSTOMER_ORDERS + "/notifications").then().statusCode(200)
                .body("id", contains(orderNotification)).body("[0].read", is(true));

        int latest = applicationId(customer);
        as(customer).get(PATH + "/latest").then().statusCode(200).body("id", is(latest));
        as(customer).get(NOTIFICATIONS + "/{id}", latest).then().statusCode(404);
        reject(admin, latest, REASON).then().statusCode(200);
        as(customer).get(NOTIFICATIONS).then().statusCode(200).body("id", contains(latest, first)).body("read",
                contains(false, true));
        as(admin).get(ADMIN_PATH).then().statusCode(200).body("id", contains(latest, first));
    }

    @Test
    @DisplayName("Approval - retains credentials, order history and account ID while scoping each session to its selected role")
    void approvalAndRoleSelection()
    {
        String customer = token(CUSTOMER);
        int accountId = as(customer).get("/v1/users/me").then().statusCode(200).extract().path("id");
        int orderId = placeOrder(customer);
        String admin = token(ADMIN);
        int id = applicationId(customer);
        approve(admin, id).then().statusCode(200).body("status", is("APPROVED"));
        approve(admin, id).then().statusCode(409);
        reject(admin, id, REASON).then().statusCode(409);
        submit(customer).then().statusCode(409);
        as(customer).get(AGENT_ORDERS).then().statusCode(403);

        String challenge = challenge();
        as(challenge).get("/v1/users/me").then().statusCode(401);
        as(challenge).get(CUSTOMER_ORDERS).then().statusCode(401);
        selectRole(customer, "CUSTOMER").then().statusCode(401);
        selectRole(challenge, "ADMIN").then().statusCode(403);
        String customerSession = roleSession(challenge, "CUSTOMER", accountId);
        String agentSession = roleSession(challenge, "DELIVERY_AGENT", accountId);
        as(customerSession).get(CUSTOMER_ORDERS).then().statusCode(200).body("id", contains(orderId));
        as(customerSession).get(AGENT_ORDERS).then().statusCode(403);
        as(agentSession).get(AGENT_ORDERS).then().statusCode(200);
        as(agentSession).get(CUSTOMER_ORDERS).then().statusCode(403);
        as(agentSession).get(PATH + "/latest").then().statusCode(403);
        as(agentSession).post("/v1/users/logout").then().statusCode(204);
        as(customerSession).get("/v1/users/me").then().statusCode(401);
        as(agentSession).get("/v1/users/me").then().statusCode(401);
        selectRole(challenge, "CUSTOMER").then().statusCode(401);
    }

    @Test
    @DisplayName("Role selection - rejects expired and invalid challenges and rechecks role membership")
    void roleSelectionRechecksMembership()
    {
        String customer = token(CUSTOMER);
        int accountId = as(customer).get("/v1/users/me").then().statusCode(200).extract().path("id");
        approve(token(ADMIN), applicationId(customer)).then().statusCode(200);
        String challenge = challenge();
        String session = roleSession(challenge, "DELIVERY_AGENT", accountId);
        var key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(signingSecret));
        String expired = Jwts.builder().issuer("mtogo-role-selection").subject(Integer.toString(accountId))
                .claim("sessionVersion", 0).expiration(Date.from(Instant.now().minusSeconds(1))).signWith(key)
                .compact();
        selectRole(expired, "DELIVERY_AGENT").then().statusCode(401);
        selectRole("invalid", "DELIVERY_AGENT").then().statusCode(401);
        jdbc.update("UPDATE users SET has_delivery_agent_role = false WHERE id = ?", accountId);
        selectRole(challenge, "DELIVERY_AGENT").then().statusCode(403);
        as(session).get(AGENT_ORDERS).then().statusCode(401);
        selectRole(challenge, "CUSTOMER").then().statusCode(200);
    }

    @Test
    @DisplayName("Concurrent submissions - only one application can become pending for a customer")
    void concurrentSubmissions() throws Exception
    {
        String customer = token(CUSTOMER);
        var statuses = concurrently(() -> submit(customer).statusCode(), () -> submit(customer).statusCode());
        assertEquals(List.of(201, 409), statuses);
        as(token(ADMIN)).get(ADMIN_PATH).then().statusCode(200).body("size()", is(1));
    }

    @Test
    @DisplayName("Concurrent decisions - only one rejection and one notification can be recorded")
    void concurrentDecisions() throws Exception
    {
        String customer = token(CUSTOMER);
        String admin = token(ADMIN);
        int id = applicationId(customer);
        var statuses = concurrently(() -> reject(admin, id, REASON).statusCode(),
                () -> reject(admin, id, "A different reason").statusCode());
        assertEquals(List.of(200, 409), statuses);
        String reason = as(customer).get(PATH + "/latest").then().statusCode(200).body("status", is("REJECTED"))
                .extract().path("rejectionReason");
        as(customer).get(NOTIFICATIONS).then().statusCode(200).body("id", contains(id));
        as(customer).get(NOTIFICATIONS + "/{id}", id).then().statusCode(200).body("rejectionReason", is(reason));
        approve(admin, id).then().statusCode(409);
        login(CUSTOMER).then().statusCode(200).body("user.role", is("CUSTOMER"));
    }

    private static List<Integer> concurrently(IntSupplier first, IntSupplier second) throws Exception
    {
        var ready = new CountDownLatch(2);
        try (var executor = Executors.newFixedThreadPool(2))
        {
            var firstResult = executor.submit(() -> awaitAndRun(ready, first));
            var secondResult = executor.submit(() -> awaitAndRun(ready, second));
            return java.util.stream.Stream
                    .of(firstResult.get(15, TimeUnit.SECONDS), secondResult.get(15, TimeUnit.SECONDS)).sorted()
                    .toList();
        }
    }

    private static int awaitAndRun(CountDownLatch ready, IntSupplier request) throws InterruptedException
    {
        ready.countDown();
        if (!ready.await(5, TimeUnit.SECONDS))
        {
            throw new IllegalStateException("Concurrent request did not reach the start barrier");
        }
        return request.getAsInt();
    }

    private int applicationId(String customer)
    {
        return submit(customer).then().statusCode(201).extract().path("id");
    }

    private int placeOrder(String customer)
    {
        Long item = jdbc.queryForObject("""
                SELECT menu_items.id FROM menu_items JOIN menus ON menus.id = menu_items.menu_id
                JOIN restaurants ON restaurants.id = menus.restaurant_id
                WHERE restaurants.name = 'MTOGO Kebab' AND menu_items.is_available ORDER BY menu_items.id LIMIT 1
                """, Long.class);
        var address = Map.of("street", "Test Street 10", "postalCode", "1165", "city", "Copenhagen");
        return as(customer).body(Map.of("lines", List.of(Map.of("menuItemId", item, "quantity", 1)), "deliveryAddress",
                address, "paymentToken", "tok_visa")).post("/v1/orders").then().statusCode(201).extract().path("id");
    }

    private int readOrderNotification(String customer)
    {
        int order = placeOrder(customer);
        as(token("kebab@mtogo.example")).body(Map.of("status", "ACCEPTED")).patch("/v1/restaurant/orders/{id}", order)
                .then().statusCode(200);
        String path = CUSTOMER_ORDERS + "/notifications";
        int id = as(customer).get(path).then().statusCode(200).body("[0].read", is(false)).extract().path("[0].id");
        as(customer).put(path + "/{id}/read", id).then().statusCode(204);
        return id;
    }

    private String registerOther()
    {
        as(null).body(Map.of("email", OTHER, "password", PASSWORD, "confirmPassword", PASSWORD, "firstName", "Other",
                "lastName", "Customer")).post("/v1/users").then().statusCode(201);
        return token(OTHER);
    }

    private String challenge()
    {
        return login(CUSTOMER).then().statusCode(200).body("roles", contains("CUSTOMER", "DELIVERY_AGENT"))
                .body("$", not(hasKey("accessToken"))).extract().path("roleSelectionToken");
    }

    private String roleSession(String challenge, String role, int accountId)
    {
        String session = selectRole(challenge, role).then().statusCode(200).body("user.id", is(accountId))
                .body("user.role", is(role)).extract().path("accessToken");
        as(session).get("/v1/users/me").then().statusCode(200).body("id", is(accountId)).body("role", is(role));
        return session;
    }

    private Response selectRole(String challenge, String role)
    {
        return as(null).body(Map.of("roleSelectionToken", challenge, "role", role)).post(SELECT_ROLE);
    }

    private Response approve(String admin, long id)
    {
        return as(admin).body(Map.of("decision", "APPROVED")).patch(ADMIN_PATH + "/{id}", id);
    }

    private Response reject(String admin, long id, String reason)
    {
        Map<String, String> body = new HashMap<>();
        body.put("rejectionReason", reason);
        return as(admin).body(body).put(ADMIN_PATH + "/{id}/rejection", id);
    }

    private Response submit(String customer)
    {
        return as(customer).body(Map.of("title", " Bicycle courier ", "description", " I can deliver on weekends ",
                "email", "other@example.test")).post(PATH);
    }

    private String token(String email)
    {
        return login(email).then().statusCode(200).extract().path("accessToken");
    }

    private Response login(String email)
    {
        return as(null).body(Map.of("email", email, "password", PASSWORD)).post("/v1/users/login");
    }

    private RequestSpecification as(String token)
    {
        var request = given().port(port).contentType(ContentType.JSON);
        return token == null ? request : request.auth().oauth2(token);
    }
}

package mtogo.feature.restaurant.presentation;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;

import java.util.List;
import java.util.Map;
import io.restassured.specification.RequestSpecification;
import mtogo.feature.order.OrderTestData;
import mtogo.security.JwtService;
import mtogo.testsupport.AuthenticatedEndpointTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;

@AuthenticatedEndpointTest
class AdminRestaurantControllerTest extends OrderTestData
{
    private static final String DEACTIVATIONS = "/v1/admin/restaurants/{id}/deactivations";

    @LocalServerPort
    int port;
    @Autowired
    JwtService tokens;

    @BeforeEach
    @Override
    protected void cleanDatabase()
    {
        jdbc.update("DELETE FROM restaurant_deactivation_reasons");
        jdbc.update("DELETE FROM restaurant_deactivations");
        super.cleanDatabase();
    }

    @ParameterizedTest(name = "[{index}] {6}")
    @CsvFileSource(resources = "/testcases/restaurant/admin-restaurant-controller/deactivate.csv", numLinesToSkip = 1)
    @DisplayName("Deactivate a restaurant - checks the role, previous activation and reasons")
    void deactivate(String role, String activation, String input, int count, int length, int expected, String reason)
    {
        long restaurantId = restaurant("MTOGO Kitchen", true);
        long managerId = restaurantManager("manager@example.test", restaurantId);
        if (activation.equals("DEACTIVATED_BY_RESTAURANT"))
        {
            request(managerId).contentType("application/json").body(Map.of("active", false))
                    .put("/v1/restaurant/activation").then().statusCode(200);
        }
        RequestSpecification caller = switch (role)
        {
            case "ANONYMOUS" -> given().port(port);
            case "RESTAURANT" -> request(managerId);
            default -> request(user("caller@example.test", role));
        };
        Object body = switch (input)
        {
            case "missing" -> Map.of();
            case "null-list" -> "{\"reasons\":null}";
            case "null-item" -> "{\"reasons\":[null]}";
            case "blank" -> Map.of("reasons", List.of(" ".repeat(length)));
            default -> Map.of("reasons", java.util.Collections.nCopies(count, "x".repeat(length)));
        };
        dynamicBody(caller, body).post(DEACTIVATIONS, restaurantId).then().statusCode(expected);
        request(managerId).get("/v1/restaurant/profile").then().statusCode(200).body("activation",
                is(expected == 201 ? "DEACTIVATED_BY_ADMIN" : activation));
    }

    @Test
    @DisplayName("Deactivate a restaurant - records reasons and lets only the restaurant's managers see them")
    void recordsDeactivationAndShowsManagerContacts()
    {
        long restaurantId = restaurant("A Kitchen", true);
        long otherRestaurantId = restaurant("B Kitchen", true);
        long adminId = user("admin@example.test", "ADMIN");
        long managerId = restaurantManager("manager@example.test", restaurantId);
        long colleagueId = restaurantManager("colleague@example.test", restaurantId);
        long otherManagerId = restaurantManager("other@example.test", otherRestaurantId);
        jdbc.update(
                "UPDATE user_profiles SET phone_number = '+4512345678' WHERE id = (SELECT profile_id FROM users WHERE id = ?)",
                managerId);

        var reasons = Map.of("reasons", List.of("  Food safety  ", "Licence expired"));
        request(adminId).contentType("application/json").body(reasons).post(DEACTIVATIONS, restaurantId).then()
                .statusCode(201).body("restaurantId", is((int) restaurantId)).body("adminId", is((int) adminId))
                .body("deactivatedAt", notNullValue()).body("reasons", contains("Food safety", "Licence expired"));
        request(adminId).contentType("application/json").body(reasons).post(DEACTIVATIONS, restaurantId).then()
                .statusCode(409);
        request(colleagueId).get("/v1/restaurant/profile").then().statusCode(200)
                .body("deactivationReasons", contains("Food safety", "Licence expired"))
                .body("acceptsOrders", is(true));
        request(otherManagerId).get("/v1/restaurant/profile").then().statusCode(200).body("deactivationReasons",
                empty());
        request(managerId).contentType("application/json").body(Map.of("active", true)).put("/v1/restaurant/activation")
                .then().statusCode(409);
        given().port(port).get("/v1/restaurants").then().statusCode(200).body("id", contains((int) otherRestaurantId));

        request(adminId).get("/v1/admin/dashboard").then().statusCode(200)
                .body("restaurants[0].activation", is("DEACTIVATED_BY_ADMIN"))
                .body("restaurants[0].acceptsOrders", is(false))
                .body("restaurants[0].managers.userId", contains((int) managerId, (int) colleagueId))
                .body("restaurants[0].managers.email", contains("manager@example.test", "colleague@example.test"))
                .body("restaurants[0].managers[0].phoneNumber", is("+4512345678"))
                .body("restaurants[0].managers[1].phoneNumber", nullValue());
        request(managerId).get("/v1/admin/dashboard").then().statusCode(403);
    }

    private static RequestSpecification dynamicBody(RequestSpecification request, Object body)
    {
        request.contentType("application/json");
        return body instanceof String json ? request.body(json) : request.body(body);
    }

    private RequestSpecification request(long userId)
    {
        return given().port(port).auth().oauth2(tokens.issue(userId, 0, primaryRole(userId)).value());
    }
}

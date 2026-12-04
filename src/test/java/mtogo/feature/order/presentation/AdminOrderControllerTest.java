package mtogo.feature.order.presentation;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.is;

import java.time.Instant;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import io.restassured.specification.RequestSpecification;
import mtogo.feature.order.OrderTestData;
import mtogo.feature.order.domain.OrderStatus;
import mtogo.feature.role.domain.RoleName;
import mtogo.security.JwtService;
import mtogo.testsupport.AuthenticatedEndpointTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;

@AuthenticatedEndpointTest
class AdminOrderControllerTest extends OrderTestData
{
    private static final String PATH = "/v1/admin/orders";
    private static final Instant PLACED_AT = Instant.parse("2026-12-01T12:00:00Z");

    @LocalServerPort
    int port;
    @Autowired
    JwtService tokens;

    @ParameterizedTest(name = "[{index}] {2}")
    @CsvFileSource(resources = "/testcases/order/admin-order-controller/get-access.csv", numLinesToSkip = 1, nullValues = "NULL")
    @DisplayName("Get all - only admins can browse orders")
    void getAccess(RoleName role, int expected, String reason)
    {
        RequestSpecification request = role == null ? given().port(port) : asRole(role);

        request.get(PATH).then().statusCode(expected);
    }

    @ParameterizedTest(name = "[{index}] {3}")
    @CsvFileSource(resources = "/testcases/order/admin-order-controller/get-parameters.csv", numLinesToSkip = 1)
    @DisplayName("Get all - validates paging and filter parameters")
    void getParameters(String parameter, String value, int expected, String reason)
    {
        asRole(RoleName.ADMIN).queryParam(parameter, value).get(PATH).then().statusCode(expected);
    }

    @ParameterizedTest(name = "[{index}] {6}")
    @CsvFileSource(resources = "/testcases/order/admin-order-controller/get-orders.csv", numLinesToSkip = 1, nullValues = "NULL")
    @DisplayName("Get all - combines filters and pages matching orders newest first")
    void getOrders(String restaurantFilter, OrderStatus status, int page, int size, int totalItems,
            String expectedOrders, String reason)
    {
        long alpha = restaurant("Alpha Sushi", true);
        long beta = restaurant("Beta Burger", false);
        long firstCustomer = customer();
        long secondCustomer = user("second@example.test", "CUSTOMER");
        long oldest = orderAt(alpha, firstCustomer, "60.00", placed());
        long middle = orderAt(beta, secondCustomer, "85.00", placed());
        long newest = orderAt(alpha, secondCustomer, "120.00", placed());
        setOrder(middle, "READY", null);
        setOrder(newest, "READY", null);
        Map<String, Integer> orderIds = Map.of("oldest", (int) oldest, "middle", (int) middle, "newest", (int) newest);
        List<Integer> expectedIds = expectedOrders == null
                ? List.of()
                : Arrays.stream(expectedOrders.split(" ")).map(orderIds::get).toList();

        RequestSpecification request = asRole(RoleName.ADMIN).queryParam("page", page).queryParam("size", size);
        if (restaurantFilter != null)
        {
            long restaurantId = restaurantFilter.equals("alpha") ? alpha : Long.MAX_VALUE;
            request.queryParam("restaurantId", restaurantId);
        }
        if (status != null)
        {
            request.queryParam("status", status.name());
        }

        request.get(PATH).then().statusCode(200).body("items.id", is(expectedIds)).body("page", is(page))
                .body("size", is(size)).body("totalItems", is(totalItems))
                .body("totalPages", is((totalItems + size - 1) / size));
    }

    @Test
    @DisplayName("Get all - defaults to the first page of ten and returns an order summary")
    void getDefaultPage()
    {
        long restaurantId = restaurant("Alpha Sushi", true);
        long orderId = orderAt(restaurantId, customer(), "60.50", placed());

        asRole(RoleName.ADMIN).get(PATH).then().statusCode(200).body("page", is(1)).body("size", is(10))
                .body("totalItems", is(1)).body("totalPages", is(1)).body("items[0].id", is((int) orderId))
                .body("items[0].restaurantId", is((int) restaurantId))
                .body("items[0].restaurantName", is("Alpha Sushi")).body("items[0].status", is("PLACED"))
                .body("items[0].statusName.english", is("Placed")).body("items[0].placedAt", is(PLACED_AT.toString()))
                .body("items[0].total", is(60.50f));
    }

    private RequestSpecification asRole(RoleName role)
    {
        String email = "requester@example.test";
        long userId = role == RoleName.RESTAURANT
                ? restaurantManager(email, restaurant("Bakery", true))
                : user(email, role.name());
        return given().port(port).auth().oauth2(tokens.issue(userId, 0, role).value());
    }

    private static EnumMap<OrderStatus, Instant> placed()
    {
        return new EnumMap<>(Map.of(OrderStatus.PLACED, PLACED_AT));
    }
}

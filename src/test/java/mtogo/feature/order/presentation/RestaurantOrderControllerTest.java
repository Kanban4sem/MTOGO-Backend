package mtogo.feature.order.presentation;

import static io.restassured.RestAssured.given;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import io.restassured.response.Response;
import io.restassured.path.json.JsonPath;
import io.restassured.specification.RequestSpecification;
import mtogo.feature.order.OrderTestData;
import mtogo.feature.order.domain.OrderService;
import mtogo.feature.order.domain.OrderStatus;
import mtogo.feature.order.presentation.dto.request.PlaceOrderDTO;
import mtogo.security.JwtService;
import mtogo.testsupport.AuthenticatedEndpointTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;

@AuthenticatedEndpointTest
class RestaurantOrderControllerTest extends OrderTestData
{
    private static final String ORDERS_PATH = "/v1/restaurant/orders";

    @LocalServerPort
    int port;
    @Autowired
    JwtService tokens;
    @Autowired
    OrderService orders;

    @Test
    @DisplayName("Get all - lists only the restaurant's orders, newest first, with their lines")
    void getAllReturnsOwnOrders()
    {
        long customerId = customer();
        long restaurantId = restaurant("Kebab restaurant", true);
        long requesterId = restaurantManager(restaurantId);
        long otherRestaurantId = restaurant("Bakery", true);
        long itemId = item(menu(restaurantId, "Lunch", true), "Kebab", "89.95");
        long firstOrderId = place(customerId, itemId);
        place(customerId, item(menu(otherRestaurantId, "Bread", true), "Bun", true));
        long latestOrderId = place(customerId, itemId);

        request(port, requesterId).get(ORDERS_PATH).then().statusCode(200)
                .body("id", contains((int) latestOrderId, (int) firstOrderId)).body("[0].status", is("PLACED"))
                .body("[0].statusName.danish", is("Bestilt")).body("[0].statusName.english", is("Placed"))
                .body("[0].total", is(179.90f)).body("[0].lines[0].name", is("Kebab"))
                .body("[0].lines[0].quantity", is(2));
    }

    @Test
    @DisplayName("API contract - the restaurant's list documents its page and PageDTO response, not the deprecated full list")
    void getAllContract()
    {
        JsonPath docs = given().port(port).get("/v3/api-docs").then().statusCode(200).extract().jsonPath();
        String operation = "paths.'" + ORDERS_PATH + "'.get.";

        assertThat(docs.getString(operation + "summary"), startsWith("List one page"));
        assertThat(docs.getList(operation + "parameters.name"), hasItems("page", "size"));
        assertThat(docs.getString(operation + "responses.'200'.content.'*/*'.schema.$ref"), containsString("PageDTO"));
        assertThat(docs.getString(operation + "responses.'400'.content.'application/problem+json'.schema.$ref"),
                containsString("ValidationProblemDTO"));
    }

    @ParameterizedTest(name = "[{index}] {3}")
    @CsvFileSource(resources = "/testcases/order/restaurant-order-controller/get-all-access.csv", numLinesToSkip = 1)
    @DisplayName("Get all - only restaurant managers can list their orders, paged or not")
    void getAllAccess(String role, boolean paged, int expected, String reason)
    {
        RequestSpecification request = switch (role)
        {
            case "ANONYMOUS" -> given().port(port);
            case "RESTAURANT" -> request(port, restaurantManager(restaurant("Empty restaurant", true)));
            default -> request(port, user("requester@example.test", role));
        };
        if (paged)
        {
            request.queryParam("page", 1);
        }

        var response = request.get(ORDERS_PATH).then().statusCode(expected);
        if (expected != 200)
        {
            response.contentType("application/problem+json").body("status", is(expected));
        } else if (paged)
        {
            response.body("items.size()", is(0)).body("totalItems", is(0)).body("totalPages", is(0));
        } else
        {
            response.body("size()", is(0));
        }
    }

    @ParameterizedTest(name = "[{index}] {4}")
    @CsvFileSource(resources = "/testcases/order/restaurant-order-controller/get-all-paging-params.csv", numLinesToSkip = 1, nullValues = "NULL")
    @DisplayName("Get all - a page is from 1, with a size from 1 to 50 and 10 by default, and a known order status")
    void getAllPagingParams(String page, String size, String status, int expected, String reason)
    {
        long restaurantId = restaurant("Kebab restaurant", true);
        long requesterId = restaurantManager(restaurantId);
        place(customer(), item(menu(restaurantId, "Lunch", true), "Kebab", true));
        RequestSpecification request = request(port, requesterId).queryParam("page", page);
        if (size != null)
        {
            request.queryParam("size", size);
        }
        if (status != null)
        {
            request.queryParam("status", status);
        }

        var response = request.get(ORDERS_PATH).then().statusCode(expected);
        if (expected == 200)
        {
            response.body("page", is(Integer.parseInt(page)))
                    .body("size", is(size == null ? 10 : Integer.parseInt(size))).body("totalItems", is(1));
        } else
        {
            response.contentType("application/problem+json").body("status", is(expected));
        }
    }

    @ParameterizedTest(name = "[{index}] {2}")
    @CsvFileSource(resources = "/testcases/order/restaurant-order-controller/get-all-transition.csv", numLinesToSkip = 1)
    @DisplayName("Get all - without a page, the list holds every order as before and ignores the size and order status")
    void getAllTransition(String query, String expected, String reason)
    {
        long restaurantId = restaurant("Kebab restaurant", true);
        long requesterId = restaurantManager(restaurantId);
        long customerId = customer();
        long itemId = item(menu(restaurantId, "Lunch", true), "Kebab", "89.95");
        long firstOrderId = place(customerId, itemId);
        long latestOrderId = place(customerId, itemId);

        var response = request(port, requesterId).get(query.equals("NONE") ? ORDERS_PATH : ORDERS_PATH + "?" + query)
                .then().statusCode(200);
        if (expected.equals("PAGE"))
        {
            response.body("items.id", contains((int) latestOrderId, (int) firstOrderId)).body("page", is(1))
                    .body("size", is(10)).body("totalItems", is(2)).body("totalPages", is(1));
        } else
        {
            response.body("id", contains((int) latestOrderId, (int) firstOrderId));
        }
    }

    @ParameterizedTest(name = "[{index}] {3}")
    @CsvFileSource(resources = "/testcases/order/restaurant-order-controller/update-status-fields.csv", numLinesToSkip = 1, nullValues = "NULL")
    @DisplayName("Update status - accepts only a status a restaurant sets and records it")
    void updateStatusFields(String status, int expected, String brokenField, String reason)
    {
        long restaurantId = restaurant("Kebab restaurant", true);
        long requesterId = restaurantManager(restaurantId);
        long orderId = place(customer(), item(menu(restaurantId, "Lunch", true), "Kebab", true));
        String body = switch (status)
        {
            case "MISSING" -> "{}";
            // 1 is the position of ACCEPTED, so a number read as a position would succeed.
            case "NUMERIC" -> "{\"status\":1}";
            default -> "{\"status\":\"" + status + "\"}";
        };

        var response = patch(request(port, requesterId), orderId, body).then().statusCode(expected);
        if (expected == 200)
        {
            OrderStatus requested = OrderStatus.valueOf(status);
            response.body("status", is(status)).body("statusName.danish", is(requested.getDanishName()))
                    .body("statusName.english", is(requested.getEnglishName()));
            assertEquals(status, readStatus(orderId));
            assertEquals(List.of("PLACED", status), orderHistory(orderId));
        } else
        {
            response.contentType("application/problem+json").body("status", is(expected));
            if (brokenField != null)
            {
                response.body("errors.field", contains(brokenField));
            }
            assertEquals("PLACED", readStatus(orderId));
            assertEquals(List.of("PLACED"), orderHistory(orderId));
        }
    }

    @ParameterizedTest(name = "[{index}] {3}")
    @CsvFileSource(resources = "/testcases/order/restaurant-order-controller/update-status-access.csv", numLinesToSkip = 1)
    @DisplayName("Update status - other restaurants, non-restaurant roles and missing orders are refused")
    void updateStatusAccess(String role, String order, int expected, String reason)
    {
        long restaurantId = restaurant("Kebab restaurant", true);
        long orderId = place(customer(), item(menu(restaurantId, "Lunch", true), "Kebab", true));
        RequestSpecification request = switch (role)
        {
            case "ANONYMOUS" -> given().port(port);
            case "RESTAURANT" ->
                request(port, restaurantManager(order.equals("OTHER") ? restaurant("Bakery", true) : restaurantId));
            default -> request(port, user("requester@example.test", role));
        };
        String requestedId = switch (order)
        {
            case "UNKNOWN" -> Long.toString(orderId + 1);
            case "INVALID" -> "invalid";
            default -> Long.toString(orderId);
        };

        patch(request, requestedId, "{\"status\":\"ACCEPTED\"}").then().statusCode(expected)
                .contentType("application/problem+json").body("status", is(expected));
        assertEquals("PLACED", readStatus(orderId));
        assertEquals(List.of("PLACED"), orderHistory(orderId));
    }

    private long restaurantManager(long restaurantId)
    {
        return restaurantManager("restaurant@example.test", restaurantId);
    }

    private long place(long customerId, long itemId)
    {
        return orders
                .place(customerId,
                        new PlaceOrderDTO(List.of(new PlaceOrderDTO.OrderLine(itemId, 2)),
                                new PlaceOrderDTO.DeliveryAddress("Test Street 10", "1165", "Copenhagen"), "tok_visa"))
                .id();
    }

    private RequestSpecification request(int serverPort, long userId)
    {
        return given().port(serverPort).auth().oauth2(tokens.issue(userId, 0, primaryRole(userId)).value());
    }

    private Response patch(RequestSpecification request, Object orderId, String body)
    {
        return request.contentType("application/json").body(body).patch(ORDERS_PATH + "/{id}", orderId);
    }
}

package mtogo.feature.restaurant.presentation;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import io.restassured.specification.RequestSpecification;
import mtogo.feature.order.OrderTestData;
import mtogo.security.JwtService;
import mtogo.testsupport.AuthenticatedEndpointTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;

@AuthenticatedEndpointTest
class MenuManagementControllerTest extends OrderTestData
{
    @LocalServerPort
    int port;
    @Autowired
    JwtService tokens;

    @Test
    @DisplayName("Manage menus - publishes changes and preserves orders when an item is taken off the menu")
    void managesMenuThroughItsLifecycle()
    {
        long restaurantId = restaurant("Bistro", true);
        long manager = restaurantManager("manager@example.test", restaurantId);
        long admin = user("admin@example.test", "ADMIN");
        long customer = customer();
        String managedMenus = managedMenus(restaurantId);
        String publicMenus = "/v1/restaurants/" + restaurantId + "/menus";

        int menuId = request(manager).body(menuBody("Lunch", false)).post(managedMenus).then().statusCode(201)
                .body("active", is(false)).body("items", empty()).extract().path("id");
        String menu = managedMenus + "/" + menuId;
        int itemId = request(admin).body(itemBody("Soup", 29.50, true)).post(menu + "/items").then().statusCode(201)
                .body("name", is("Soup")).extract().path("id");
        String item = menu + "/items/" + itemId;

        given().port(port).get(publicMenus).then().statusCode(200).body("size()", is(0));
        request(manager).get(managedMenus).then().statusCode(200).body("[0].active", is(false)).body("[0].items[0].id",
                is(itemId));
        request(admin).body(menuBody("Dinner", true)).put(menu).then().statusCode(200).body("name", is("Dinner"));
        request(manager).body(itemBody("Tomato soup", 35.25, true)).put(item).then().statusCode(200).body("id",
                is(itemId));
        given().port(port).get(publicMenus).then().statusCode(200).body("[0].name", is("Dinner"))
                .body("[0].items[0].name", is("Tomato soup")).body("[0].items[0].price", is(35.25f));

        var order = placeOrder(List.of(line(itemId, 1)));
        int orderId = request(customer).body(order).post("/v1/orders").then().statusCode(201).extract().path("id");
        request(manager).body(itemBody("Soup of the day", 42.50, true)).put(item).then().statusCode(200);
        request(manager).body(Map.of("available", false)).put(item + "/availability").then().statusCode(200)
                .body("available", is(false)).body("name", is("Soup of the day")).body("price", is(42.50f));
        given().port(port).get(publicMenus).then().statusCode(200).body("[0].items", empty());
        request(admin).get(managedMenus).then().statusCode(200).body("[0].items[0].available", is(false));
        request(customer).get("/v1/customer/orders/{id}", orderId).then().statusCode(200)
                .body("lines[0].menuItemId", is(itemId)).body("lines[0].name", is("Tomato soup"))
                .body("lines[0].unitPrice", is(35.25f));
        request(customer).body(order).post("/v1/orders").then().statusCode(409);

        request(admin).body(Map.of("available", true)).put(item + "/availability").then().statusCode(200);
        given().port(port).get(publicMenus).then().statusCode(200).body("[0].items[0].id", is(itemId));

        request(manager).body(menuBody("Dinner", false)).put(menu).then().statusCode(200).body("active", is(false));
        given().port(port).get(publicMenus).then().statusCode(200).body("size()", is(0));
    }

    @ParameterizedTest(name = "[{index}] {2}")
    @CsvFileSource(resources = "/testcases/restaurant/menu-management-controller/manage-access.csv", numLinesToSkip = 1)
    @DisplayName("Manage menus - checks the role and restaurant assignment for every operation")
    void managesMenusWithinRoleAndAssignment(String actor, int expected, String reason)
    {
        long restaurantId = restaurant("Bistro", false);
        long menuId = menu(restaurantId, "Lunch", false);
        long itemId = item(menuId, "Soup", false);
        String menus = managedMenus(restaurantId);
        String menu = menus + "/" + menuId;
        String item = menu + "/items/" + itemId;
        RequestSpecification request = switch (actor)
        {
            case "ANONYMOUS" -> given().port(port).contentType("application/json");
            case "OWNER" -> request(restaurantManager("owner@example.test", restaurantId));
            case "OTHER_MANAGER" -> request(restaurantManager("other@example.test", restaurant("Other", true)));
            case "UNASSIGNED_MANAGER" -> request(user("unassigned@example.test", "RESTAURANT"));
            default -> request(user("requester@example.test", actor));
        };

        request.get(menus).then().statusCode(expected);
        int createStatus = expected == 200 ? 201 : expected;
        request.body(menuBody("Dinner", true)).post(menus).then().statusCode(createStatus);
        request.body(menuBody("Updated lunch", true)).put(menu).then().statusCode(expected);
        request.body(itemBody("Sandwich", 25, true)).post(menu + "/items").then().statusCode(createStatus);
        request.body(itemBody("Updated soup", 30, true)).put(item).then().statusCode(expected);
        request.body(Map.of("available", false)).put(item + "/availability").then().statusCode(expected);

        long admin = user("inspector@example.test", "ADMIN");
        request(admin).get(menus).then().statusCode(200)
                .body("[0].name", is(expected == 200 ? "Updated lunch" : "Lunch"))
                .body("[0].items[0].name", is(expected == 200 ? "Updated soup" : "Soup"))
                .body("size()", is(expected == 200 ? 2 : 1)).body("[0].items.size()", is(expected == 200 ? 2 : 1));
    }

    @ParameterizedTest(name = "[{index}] {2}")
    @CsvFileSource(resources = "/testcases/restaurant/menu-management-controller/manage-path.csv", numLinesToSkip = 1)
    @DisplayName("Manage menus - resolves nested IDs only within the specified restaurant and menu")
    void resolvesNestedIdsWithinTheirParents(String mismatch, int expected, String reason)
    {
        long restaurantId = restaurant("Bistro", true);
        long otherRestaurant = restaurant("Other", true);
        long menuId = menu(restaurantId, "Lunch", true);
        long otherMenu = menu(otherRestaurant, "Foreign lunch", true);
        long siblingMenu = menu(restaurantId, "Dinner", true);
        long itemId = item(menuId, "Soup", true);
        String menus = managedMenus(restaurantId);
        long manager = restaurantManager("owner@example.test", restaurantId);
        long admin = user("admin@example.test", "ADMIN");

        switch (mismatch)
        {
            case "restaurantMissing" -> {
                String missing = managedMenus(Long.MAX_VALUE);
                request(admin).get(missing).then().statusCode(expected);
                request(admin).body(menuBody("Lunch", true)).post(missing).then().statusCode(expected);
            }
            case "menuUnknown", "menuZero", "menuNegative", "menuMalformed", "menuForeign" -> {
                String invalidId = switch (mismatch)
                {
                    case "menuUnknown" -> Long.toString(Long.MAX_VALUE);
                    case "menuZero" -> "0";
                    case "menuNegative" -> "-1";
                    case "menuMalformed" -> "lunch";
                    default -> Long.toString(otherMenu);
                };
                String menu = menus + "/" + invalidId;
                request(manager).body(menuBody("Changed", false)).put(menu).then().statusCode(expected);
                request(manager).body(itemBody("Sandwich", 25, true)).post(menu + "/items").then().statusCode(expected);
            }
            case "itemMissing", "itemSiblingMenu", "itemForeignRestaurant" -> {
                String item = switch (mismatch)
                {
                    case "itemMissing" -> menus + "/" + menuId + "/items/" + Long.MAX_VALUE;
                    case "itemSiblingMenu" -> menus + "/" + siblingMenu + "/items/" + itemId;
                    default -> managedMenus(otherRestaurant) + "/" + menuId + "/items/" + itemId;
                };
                request(admin).body(itemBody("Changed soup", 30, false)).put(item).then().statusCode(expected);
                request(admin).body(Map.of("available", false)).put(item + "/availability").then().statusCode(expected);
            }
            default -> throw new IllegalArgumentException(mismatch);
        }

        request(manager).get(menus).then().statusCode(200).body("[0].items[0].name", is("Soup"))
                .body("[0].items[0].available", is(true));
        request(admin).get(managedMenus(otherRestaurant)).then().statusCode(200).body("[0].name", is("Foreign lunch"))
                .body("[0].items", empty());
    }

    @ParameterizedTest(name = "[{index}] {4}")
    @CsvFileSource(resources = "/testcases/restaurant/menu-management-controller/save-menu-fields.csv", numLinesToSkip = 1)
    @DisplayName("Save menu - validates the menu fields on creation and updates")
    void validatesMenuFields(String field, String input, String value, int expected, String reason)
    {
        long restaurantId = restaurant("Bistro", true);
        long manager = restaurantManager("manager@example.test", restaurantId);
        long menuId = menu(restaurantId, "Lunch", false);
        String menus = managedMenus(restaurantId);
        Map<String, Object> body = new HashMap<>(menuBody("New name", true));
        setField(body, field, input, value);

        request(manager).body(body).post(menus).then().statusCode(expected == 200 ? 201 : expected);
        request(manager).body(body).put(menus + "/" + menuId).then().statusCode(expected);
    }

    @ParameterizedTest(name = "[{index}] {4}")
    @CsvFileSource(resources = "/testcases/restaurant/menu-management-controller/save-item-fields.csv", numLinesToSkip = 1)
    @DisplayName("Save item - validates menu item fields on creation and updates")
    void validatesItemFields(String field, String input, String value, int expected, String reason)
    {
        long restaurantId = restaurant("Bistro", true);
        long manager = restaurantManager("manager@example.test", restaurantId);
        long menuId = menu(restaurantId, "Lunch", true);
        long itemId = item(menuId, "Soup", true);
        String items = managedMenus(restaurantId) + "/" + menuId + "/items";
        Map<String, Object> body = new HashMap<>(itemBody("Salad", 25, true));
        setField(body, field, input, value);

        request(manager).body(body).post(items).then().statusCode(expected == 200 ? 201 : expected);
        request(manager).body(body).put(items + "/" + itemId).then().statusCode(expected);
    }

    @ParameterizedTest(name = "[{index}] {2}")
    @CsvFileSource(resources = "/testcases/restaurant/menu-management-controller/update-availability-fields.csv", numLinesToSkip = 1)
    @DisplayName("Update availability - requires an explicit boolean")
    void requiresAvailabilityFlag(String json, int expected, String reason)
    {
        long restaurantId = restaurant("Bistro", true);
        long manager = restaurantManager("manager@example.test", restaurantId);
        long menuId = menu(restaurantId, "Lunch", true);
        long itemId = item(menuId, "Soup", true);

        request(manager).body(json)
                .put(managedMenus(restaurantId) + "/" + menuId + "/items/" + itemId + "/availability").then()
                .statusCode(expected).contentType("application/problem+json").body("status", is(expected));
    }

    private static void setField(Map<String, Object> body, String field, String input, String value)
    {
        switch (input)
        {
            case "missing" -> body.remove(field);
            case "null" -> body.put(field, null);
            case "empty" -> body.put(field, "");
            case "blank" -> body.put(field, "  ");
            case "text" -> body.put(field, value);
            case "length" -> body.put(field, "a".repeat(Integer.parseInt(value)));
            case "imageLength" -> body.put(field, "/" + "a".repeat(Integer.parseInt(value) - 1));
            case "decimal" -> body.put(field, new BigDecimal(value));
            case "boolean" -> body.put(field, Boolean.valueOf(value));
            default -> throw new IllegalArgumentException(input);
        }
    }

    private static String managedMenus(long restaurantId)
    {
        return "/v1/restaurant-management/restaurants/" + restaurantId + "/menus";
    }

    private static Map<String, Object> menuBody(String name, boolean active)
    {
        return Map.of("name", name, "description", "Seasonal dishes", "active", active);
    }

    private static Map<String, Object> itemBody(String name, double price, boolean available)
    {
        return Map.of("name", name, "description", "Served warm", "price", price, "imageUrl", "/images/soup.jpg",
                "available", available);
    }

    private RequestSpecification request(long userId)
    {
        return given().port(port).auth().oauth2(tokens.issue(userId, 0, primaryRole(userId)).value())
                .contentType("application/json");
    }
}

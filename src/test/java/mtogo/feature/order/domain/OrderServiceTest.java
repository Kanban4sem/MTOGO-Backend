package mtogo.feature.order.domain;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static mtogo.testsupport.StatementCountUtil.countStatements;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;
import jakarta.persistence.EntityManagerFactory;
import mtogo.exceptions.ApiException;
import mtogo.exceptions.BadRequestException;
import mtogo.testsupport.FakeAddressRegister;
import mtogo.feature.commission.domain.CommissionService;
import mtogo.feature.commission.presentation.dto.request.ReplaceSalesTiersDTO;
import mtogo.feature.commission.presentation.dto.request.SaveCommissionScaleDTO;
import mtogo.feature.commission.CommissionTestData;
import mtogo.feature.order.presentation.dto.request.PlaceOrderDTO;
import mtogo.feature.order.presentation.dto.request.UpdateDeliveryAgentOrderDTO;
import mtogo.feature.order.presentation.dto.request.UpdateRestaurantOrderStatusDTO;
import mtogo.feature.order.presentation.dto.response.CustomerOrderDTO;
import mtogo.feature.order.presentation.dto.response.CustomerOrderSummaryDTO;
import mtogo.feature.order.presentation.dto.response.DeliveryAddressDTO;
import mtogo.feature.order.presentation.dto.response.DeliveryAgentOrderDTO;
import mtogo.feature.order.presentation.dto.response.OrderDTO;
import mtogo.feature.order.presentation.dto.response.OrderLineDTO;
import mtogo.feature.order.presentation.dto.response.RestaurantOrderDTO;
import mtogo.feature.order.presentation.dto.response.PageDTO;
import mtogo.testsupport.BrokenRuleUtil;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

@SpringBootTest
class OrderServiceTest extends CommissionTestData
{
    // Every move in these tests is recorded at this time.
    private static final Instant NOW = Instant.parse("2026-11-25T12:00:00Z");
    private static final String SECOND_TIER_MINIMUM = "1000.00";

    @Autowired
    OrderService orders;
    @Autowired
    CommissionService commissions;
    @Autowired
    FakeAddressRegister register;
    @Autowired
    EntityManagerFactory entityManagerFactory;

    // The scales a delivery can get, or none. With an order total of 125.00 DKK,
    // each gives different amounts.
    enum Scale
    {
        NONE(null, null), DEFAULT("6.00", "5.00"), SECOND_TIER("3.00", "4.00"), OWN("1.00", "2.00");

        final Map<String, Object> amounts = new HashMap<>();

        Scale(String commission, String serviceFee)
        {
            amounts.put("commission", commission == null ? null : new BigDecimal(commission));
            amounts.put("service_fee", serviceFee == null ? null : new BigDecimal(serviceFee));
        }
    }

    // The sales window runs from 30 days before the delivery to the delivery, both
    // included.
    enum WindowEdge
    {
        START, END
    }

    @TestConfiguration
    static class FixedClock
    {
        @Bean
        @Primary
        Clock fixedClock()
        {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }
    }

    @ParameterizedTest(name = "[{index}] {2}")
    @CsvFileSource(resources = "/testcases/order/order-service/place-items.csv", numLinesToSkip = 1)
    @DisplayName("Place - orders only known, distinct and orderable menu items from one restaurant")
    void placeChecksMenuItems(String menuItems, String expected, String reason)
    {
        long customerId = customer();
        long restaurantId = restaurant("Requested", !menuItems.equals("notAcceptingOrders"));
        if (menuItems.equals("deactivatedRestaurant"))
        {
            jdbc.update("UPDATE restaurants SET activation = 'DEACTIVATED_BY_RESTAURANT' WHERE id = ?", restaurantId);
        }
        long menuId = menu(restaurantId, "Lunch", !menuItems.equals("inactiveMenu"));
        long itemId = item(menuId, "Meal", !menuItems.equals("unavailable"));
        List<PlaceOrderDTO.OrderLine> lines = switch (menuItems)
        {
            case "unknown" -> List.of(new PlaceOrderDTO.OrderLine(itemId + 1000, 1));
            case "repeated" -> List.of(new PlaceOrderDTO.OrderLine(itemId, 1), new PlaceOrderDTO.OrderLine(itemId, 2));
            case "twoRestaurants" -> {
                long otherMenuId = menu(restaurant("Other", true), "Other lunch", true);
                yield List.of(new PlaceOrderDTO.OrderLine(itemId, 1),
                        new PlaceOrderDTO.OrderLine(item(otherMenuId, "Other meal", true), 1));
            }
            default -> List.of(new PlaceOrderDTO.OrderLine(itemId, 1));
        };
        PlaceOrderDTO request = placeOrder(lines, "tok_visa");

        if (expected.equals("ACCEPT"))
        {
            OrderDTO result = orders.place(customerId, request);
            assertThat(result.restaurantId(), is(restaurantId));
            assertThat(result.lines().stream().map(OrderLineDTO::menuItemId).toList(), contains(itemId));
        } else
        {
            ApiException exception = assertThrows(ApiException.class, () -> orders.place(customerId, request));
            assertThat(exception.getClass().getSimpleName(), is(expected));
            assertThat(orderRows(), is(0L));
        }
    }

    @ParameterizedTest(name = "[{index}] {2}")
    @CsvFileSource(resources = "/testcases/order/order-service/place-payment.csv", numLinesToSkip = 1)
    @DisplayName("Place - saves the order only when the payment is confirmed")
    void placeDependsOnPayment(String paymentToken, String expected, String reason)
    {
        long customerId = customer();
        long itemId = item(menu(restaurant("Requested", true), "Lunch", true), "Meal", true);
        PlaceOrderDTO request = placeOrder(List.of(new PlaceOrderDTO.OrderLine(itemId, 2)), paymentToken);

        if (expected.equals("ACCEPT"))
        {
            OrderDTO result = orders.place(customerId, request);
            assertThat(result.status(), is(OrderStatus.PLACED));
            assertThat(jdbc.queryForObject("SELECT count(*) FROM orders WHERE id = ?", Long.class, result.id()),
                    is(1L));
        } else
        {
            ApiException exception = assertThrows(ApiException.class, () -> orders.place(customerId, request));
            assertThat(exception.getClass().getSimpleName(), is(expected));
            assertThat(exception.getBody().getDetail(), is("The payment was declined"));
            assertThat(orderRows(), is(0L));
        }
    }

    @ParameterizedTest(name = "[{index}] {6}")
    @CsvFileSource(resources = "/testcases/order/order-service/place-delivery-address.csv", numLinesToSkip = 1)
    @DisplayName("Place - selects and saves the delivery address according to the customer's choice")
    void placeSelectsDeliveryAddress(String profileAddress, boolean hasNewAddress, boolean useDefaultAddress,
            boolean saveAsDefault, String paymentToken, String expected, String reason)
    {
        long customerId = customer();
        String originalStreet = profileAddress.equals("complete") || profileAddress.equals("notDefault")
                ? "Old Street 1"
                : null;
        if (!profileAddress.equals("none"))
        {
            long postalCodeId = jdbc.queryForObject("""
                    INSERT INTO postal_codes (code, city, country) VALUES ('2800', 'Kongens Lyngby', 'Denmark')
                    RETURNING id
                    """, Long.class);
            long addressId = jdbc.queryForObject(
                    "INSERT INTO addresses (street, postal_code_id, is_default) VALUES (?, ?, ?) RETURNING id",
                    Long.class, originalStreet, postalCodeId, !profileAddress.equals("notDefault"));
            jdbc.update(
                    "UPDATE user_profiles SET address_id = ? WHERE id = (SELECT profile_id FROM users WHERE id = ?)",
                    addressId, customerId);
        }
        long rowsBefore = orderRows();
        long itemId = item(menu(restaurant("Requested", true), "Lunch", true), "Meal", true);
        PlaceOrderDTO.DeliveryAddress newAddress = hasNewAddress
                ? new PlaceOrderDTO.DeliveryAddress(" Testvej 67 ", "2900", " Hellerup ")
                : null;
        PlaceOrderDTO request = new PlaceOrderDTO(List.of(new PlaceOrderDTO.OrderLine(itemId, 1)), newAddress,
                paymentToken, useDefaultAddress, saveAsDefault);

        String expectedProfileStreet = originalStreet;
        if (expected.equals("ACCEPT"))
        {
            OrderDTO order = orders.place(customerId, request);
            DeliveryAddressDTO expectedAddress = useDefaultAddress
                    ? new DeliveryAddressDTO("Old Street 1", "2800", "Kongens Lyngby", "Denmark")
                    : new DeliveryAddressDTO("Testvej 67", "2900", "Hellerup", "Denmark");
            assertThat(order.deliveryAddress(), is(expectedAddress));
            if (saveAsDefault)
            {
                expectedProfileStreet = "Testvej 67";
            }
        } else
        {
            ApiException exception = assertThrows(ApiException.class, () -> orders.place(customerId, request));
            assertThat(exception.getClass().getSimpleName(), is(expected));
            assertThat(orderRows(), is(rowsBefore));
        }
        assertThat(jdbc.queryForObject("""
                SELECT a.street FROM users u JOIN user_profiles p ON p.id = u.profile_id
                LEFT JOIN addresses a ON a.id = p.address_id WHERE u.id = ?
                """, String.class, customerId), is(expectedProfileStreet));
    }

    @ParameterizedTest(name = "[{index}] {4}")
    @CsvFileSource(resources = "/testcases/order/order-service/place-delivery-address-register.csv", numLinesToSkip = 1, nullValues = "NULL")
    @DisplayName("Place - checks only an entered delivery address against the address register")
    void placeChecksEnteredAddressAgainstRegister(FakeAddressRegister.Answer answer, String source, String expected,
            String expectedField, String reason)
    {
        long customerId = customer();
        long defaultId = completeDefaultAddress(customerId);
        long itemId = item(menu(restaurant("Requested", true), "Lunch", true), "Meal", true);
        List<PlaceOrderDTO.OrderLine> lines = List.of(new PlaceOrderDTO.OrderLine(itemId, 1));
        PlaceOrderDTO.DeliveryAddress entered = new PlaceOrderDTO.DeliveryAddress("Nørregade 10", "1165", "Kbh K");
        PlaceOrderDTO request = switch (source)
        {
            case "ENTERED" -> new PlaceOrderDTO(lines, entered, "tok_visa", false, false, null);
            case "ENTERED_AS_DEFAULT" -> new PlaceOrderDTO(lines, entered, "tok_visa", false, true, null);
            case "SAVED" -> new PlaceOrderDTO(lines, null, "tok_visa", false, false, defaultId);
            default -> new PlaceOrderDTO(lines, null, "tok_visa", true, false, null);
        };
        register.answer(answer);
        long rowsBefore = orderRows();

        if (expected.equals("ACCEPT"))
        {
            OrderDTO order = orders.place(customerId, request);
            String expectedCity = source.startsWith("ENTERED") ? FakeAddressRegister.REGISTER_CITY : "Kongens Lyngby";
            assertThat(order.deliveryAddress().city(), is(expectedCity));
            assertThat(jdbc.queryForObject("""
                    SELECT p.city FROM orders o JOIN addresses a ON a.id = o.delivery_address_id
                    JOIN postal_codes p ON p.id = a.postal_code_id WHERE o.id = ?
                    """, String.class, order.id()), is(expectedCity));
            assertThat(defaultCity(customerId),
                    is(source.equals("ENTERED_AS_DEFAULT") ? expectedCity : "Kongens Lyngby"));
        } else
        {
            ApiException exception = assertThrows(ApiException.class, () -> orders.place(customerId, request));
            assertThat(exception.getClass().getSimpleName(), is(expected));
            assertThat(BrokenRuleUtil.fields(exception), contains(expectedField));
            assertThat(orderRows(), is(rowsBefore));
            assertThat(defaultCity(customerId), is("Kongens Lyngby"));
        }
    }

    @Test
    @DisplayName("Place - checks an entered delivery address before the payment")
    void placeChecksAddressBeforePayment()
    {
        long customerId = customer();
        long itemId = item(menu(restaurant("Requested", true), "Lunch", true), "Meal", true);
        register.answer(FakeAddressRegister.Answer.UNKNOWN);

        // A declined payment would answer PaymentRequiredException, had it been charged
        // first.
        ApiException exception = assertThrows(ApiException.class,
                () -> orders.place(customerId, placeOrder(List.of(new PlaceOrderDTO.OrderLine(itemId, 1)), "decline")));

        assertThat(exception, instanceOf(BadRequestException.class));
    }

    @Test
    @DisplayName("Place - copies each menu item's name and unit price and sums the order total over the order lines")
    void placeCopiesMenuItemsAndSumsTotal()
    {
        long customerId = customer();
        long menuId = menu(restaurant("Requested", true), "Lunch", true);
        long kebabId = item(menuId, "Kebab", "89.95");
        long breadId = item(menuId, "Bread", "25.00");

        OrderDTO result = orders.place(customerId, placeOrder(
                List.of(new PlaceOrderDTO.OrderLine(kebabId, 2), new PlaceOrderDTO.OrderLine(breadId, 3)), "tok_visa"));

        assertThat(result.lines(),
                contains(new OrderLineDTO(kebabId, "Kebab", new BigDecimal("89.95"), 2, new BigDecimal("179.90")),
                        new OrderLineDTO(breadId, "Bread", new BigDecimal("25.00"), 3, new BigDecimal("75.00"))));
        assertThat(result.total(), is(new BigDecimal("254.90")));
        assertThat(jdbc.queryForObject("SELECT total FROM orders WHERE id = ?", BigDecimal.class, result.id()),
                is(new BigDecimal("254.90")));
    }

    @Test
    @DisplayName("Place - a later change to a menu item does not change the placed order")
    void placedOrderKeepsMenuItemAsOrdered()
    {
        long customerId = customer();
        long itemId = item(menu(restaurant("Requested", true), "Lunch", true), "Kebab", "89.95");
        OrderDTO result = orders.place(customerId,
                placeOrder(List.of(new PlaceOrderDTO.OrderLine(itemId, 2)), "tok_visa"));

        jdbc.update("UPDATE menu_items SET name = 'Renamed', price = 120.00 WHERE id = ?", itemId);

        assertThat(jdbc.queryForMap("SELECT name, unit_price FROM order_lines WHERE order_id = ?", result.id()),
                allOf(hasEntry("name", (Object) "Kebab"), hasEntry("unit_price", (Object) new BigDecimal("89.95"))));
        assertThat(jdbc.queryForObject("SELECT total FROM orders WHERE id = ?", BigDecimal.class, result.id()),
                is(new BigDecimal("179.90")));
    }

    @Test
    @DisplayName("Place - records the website channel, the Placed status and when the order was placed")
    void placeRecordsChannelStatusAndTime()
    {
        long customerId = customer();
        long itemId = item(menu(restaurant("Requested", true), "Lunch", true), "Meal", true);

        OrderDTO result = orders.place(customerId,
                placeOrder(List.of(new PlaceOrderDTO.OrderLine(itemId, 1)), "tok_visa"));

        assertThat(result.channel(), is(OrderChannel.WEBSITE));
        assertThat(result.status(), is(OrderStatus.PLACED));
        assertThat(result.placedAt(), is(NOW));
        assertThat(jdbc.queryForMap("SELECT channel, status FROM orders WHERE id = ?", result.id()),
                allOf(hasEntry("channel", (Object) "WEBSITE"), hasEntry("status", (Object) "PLACED")));
        var changes = jdbc.queryForList("SELECT status, changed_at FROM order_status_changes WHERE order_id = ?",
                result.id());
        assertThat(changes, hasSize(1));
        assertThat(changes.getFirst().get("status"), is("PLACED"));
        assertThat(((Timestamp) changes.getFirst().get("changed_at")).toInstant(), is(result.placedAt()));
    }

    @Test
    @DisplayName("Place - the order belongs to the customer and the restaurant and is delivered in Denmark")
    void placeRecordsOwnersAndDeliveryAddress()
    {
        long customerId = customer();
        long restaurantId = restaurant("Requested", true);
        long itemId = item(menu(restaurantId, "Lunch", true), "Meal", true);

        OrderDTO result = orders.place(customerId,
                placeOrder(List.of(new PlaceOrderDTO.OrderLine(itemId, 1)), "tok_visa"));

        assertThat(jdbc.queryForMap("SELECT customer_id, restaurant_id FROM orders WHERE id = ?", result.id()),
                allOf(hasEntry("customer_id", (Object) customerId), hasEntry("restaurant_id", (Object) restaurantId)));
        assertThat(result.restaurantId(), is(restaurantId));
        assertThat(result.deliveryAddress().street(), is("Nørregade 10"));
        assertThat(result.deliveryAddress().postalCode(), is("1165"));
        assertThat(result.deliveryAddress().city(), is("København K"));
        assertThat(result.deliveryAddress().country(), is("Denmark"));
        assertThat(jdbc.queryForMap("""
                SELECT a.street, p.code, p.city, p.country FROM orders o
                JOIN addresses a ON a.id = o.delivery_address_id JOIN postal_codes p ON p.id = a.postal_code_id
                WHERE o.id = ?
                """, result.id()), allOf(hasEntry("street", (Object) "Nørregade 10"), hasEntry("code", (Object) "1165"),
                hasEntry("city", (Object) "København K"), hasEntry("country", (Object) "Denmark")));
    }

    @ParameterizedTest(name = "[{index}] {2}")
    @CsvFileSource(resources = "/testcases/order/order-service/get-customer-order-access.csv", numLinesToSkip = 1)
    @DisplayName("Get customer order - a customer can read only their own order")
    void getCustomerOrderChecksOwnership(String order, String expected, String reason)
    {
        long customerId = customer();
        long ownerId = order.equals("OTHER") ? user("other@example.test", "CUSTOMER") : customerId;
        long placedId = order(ownerId, restaurant("Requested", true));
        long orderId = order.equals("UNKNOWN") ? placedId + 1 : placedId;

        if (expected.equals("ACCEPT"))
        {
            CustomerOrderDTO result = orders.getCustomerOrder(customerId, orderId);
            assertThat(result.id(), is(orderId));
        } else
        {
            ApiException exception = assertThrows(ApiException.class,
                    () -> orders.getCustomerOrder(customerId, orderId));
            assertThat(exception.getClass().getSimpleName(), is(expected));
        }
    }

    @ParameterizedTest(name = "[{index}] {4}")
    @CsvFileSource(resources = "/testcases/order/order-service/update-restaurant-order-status-transition.csv", numLinesToSkip = 1)
    @DisplayName("Update restaurant order status - only statuses a restaurant sets, on its own order and allowed by the order lifecycle, are recorded")
    void updateRestaurantOrderStatusFollowsLifecycle(String order, OrderStatus currentStatus,
            OrderStatus requestedStatus, String expected, String reason)
    {
        long restaurantId = restaurant("Requested", true);
        long requesterId = restaurantManager("restaurant@example.test",
                order.equals("OTHER") ? restaurant("Other", true) : restaurantId);
        long placedId = order(customer(), restaurantId);
        setOrder(placedId, currentStatus.name(), null);
        long orderId = order.equals("UNKNOWN") ? placedId + 1 : placedId;
        List<String> previousHistory = orderHistory(placedId);
        UpdateRestaurantOrderStatusDTO request = new UpdateRestaurantOrderStatusDTO(requestedStatus);

        if (expected.equals("ACCEPT"))
        {
            RestaurantOrderDTO result = orders.updateRestaurantOrderStatus(requesterId, orderId, request);
            assertThat(result.status(), is(requestedStatus));
            assertThat(readStatus(orderId), is(requestedStatus.name()));
            assertThat(orderHistory(orderId), is(append(previousHistory, requestedStatus.name())));
        } else
        {
            ApiException exception = assertThrows(ApiException.class,
                    () -> orders.updateRestaurantOrderStatus(requesterId, orderId, request));
            assertThat(exception.getClass().getSimpleName(), is(expected));
            assertThat(readStatus(placedId), is(currentStatus.name()));
            assertThat(orderHistory(placedId), is(previousHistory));
        }
    }

    @ParameterizedTest(name = "[{index}] {4}")
    @CsvFileSource(resources = "/testcases/order/order-service/update-delivery-agent-order-action.csv", numLinesToSkip = 1, nullValues = "NULL")
    @DisplayName("Update delivery agent order - each delivery action depends on the order status and on who has taken the order")
    void updateDeliveryAgentOrderChecksStatusAndAgent(DeliveryAction action, OrderStatus status, String assignedTo,
            String expected, String reason)
    {
        long agentId = deliveryAgent("me");
        long otherAgentId = deliveryAgent("other");
        long placedId = order(customer(), restaurant("Requested", true));
        Long assignedAgentId = assignedAgent(assignedTo, agentId, otherAgentId);
        if (status != null)
        {
            setOrder(placedId, status.name(), assignedAgentId);
        }
        long orderId = status == null ? placedId + 1 : placedId;
        UpdateDeliveryAgentOrderDTO request = new UpdateDeliveryAgentOrderDTO(action);

        if (expected.equals("ACCEPT"))
        {
            DeliveryAgentOrderDTO result = orders.updateDeliveryAgentOrder(agentId, orderId, request);
            OrderStatus expectedStatus = switch (action)
            {
                case TAKE -> OrderStatus.READY;
                case PICK_UP -> OrderStatus.PICKED_UP;
                case DELIVER -> OrderStatus.DELIVERED;
            };
            assertThat(result.status(), is(expectedStatus));
            assertThat(result.isAssignedToMe(), is(true));
            assertThat(readStatus(orderId), is(expectedStatus.name()));
            assertThat(readDeliveryAgent(orderId), is(agentId));
        } else
        {
            String previousStatus = readStatus(placedId);
            ApiException exception = assertThrows(ApiException.class,
                    () -> orders.updateDeliveryAgentOrder(agentId, orderId, request));
            assertThat(exception.getClass().getSimpleName(), is(expected));
            assertThat(readStatus(placedId), is(previousStatus));
            assertThat(readDeliveryAgent(placedId), is(assignedAgentId));
        }
    }

    @ParameterizedTest(name = "[{index}] {3}")
    @CsvFileSource(resources = "/testcases/order/order-service/get-delivery-agent-orders-visibility.csv", numLinesToSkip = 1)
    @DisplayName("Get delivery agent orders - lists ready orders no one has taken and every order the agent has taken")
    void getDeliveryAgentOrdersShowsAvailableAndOwnOrders(OrderStatus status, String assignedTo, String expected,
            String reason)
    {
        long agentId = deliveryAgent("me");
        long otherAgentId = deliveryAgent("other");
        long orderId = order(customer(), restaurant("Requested", true));
        Long assignedAgentId = assignedAgent(assignedTo, agentId, otherAgentId);
        setOrder(orderId, status.name(), assignedAgentId);

        List<Long> listed = orders.getDeliveryAgentOrders(agentId).stream().map(DeliveryAgentOrderDTO::id).toList();

        assertThat(listed.contains(orderId), is(expected.equals("LISTED")));
    }

    @ParameterizedTest(name = "[{index}] {3}")
    @CsvFileSource(resources = "/testcases/order/order-service/get-orders-statement-count.csv", numLinesToSkip = 1)
    @DisplayName("Get orders - runs the same number of SQL statements however many orders the list holds")
    void getOrdersRunsTheSameStatementsHoweverManyOrders(OrderList list, int fewOrders, int manyOrders, String reason)
    {
        long restaurantId = restaurant("Listed", true);
        long customerId = customer();
        long agentId = deliveryAgent("me");
        long userId = switch (list)
        {
            case RESTAURANT -> restaurantManager("manager@example.test", restaurantId);
            case CUSTOMER -> customerId;
            case DELIVERY_AGENT -> agentId;
        };
        // A restaurant's list holds only its own orders. The other lists spread
        // theirs over two restaurants, so a restaurant loaded per order would add
        // a statement to the longer list.
        Map<Long, String> restaurants = new LinkedHashMap<>();
        restaurants.put(restaurantId, "Listed");
        if (list != OrderList.RESTAURANT)
        {
            restaurants.put(restaurant("Other", true), "Other");
        }
        ListedOrders listedOrders = new ListedOrders(restaurants, customerId, agentId);

        listedOrders.add(fewOrders);
        long fewStatements = countStatements(entityManagerFactory, () -> listed(list, userId));
        listedOrders.add(manyOrders - fewOrders);
        long manyStatements = countStatements(entityManagerFactory, () -> listed(list, userId));

        assertThat(manyStatements, is(fewStatements));
        assertThat(listed(list, userId), is(listedOrders.expected(list)));
    }

    @ParameterizedTest(name = "[{index}] {5}")
    @CsvFileSource(resources = "/testcases/order/order-service/get-order-pages.csv", numLinesToSkip = 1)
    @DisplayName("Get order pages - each page holds its part of the list, newest first, with the list's totals, and at most 50 orders")
    void getOrderPagesHoldTheirPartOfTheList(OrderList list, int orderCount, int page, int size, int expected,
            String reason)
    {
        assertPageWindow(list, orderCount, page, size, expected);
    }

    @ParameterizedTest(name = "[{index}] {2}")
    @CsvFileSource(resources = "/testcases/order/order-service/get-restaurant-orders-by-status.csv", numLinesToSkip = 1, nullValues = "NULL")
    @DisplayName("Get restaurant order page - holds only the restaurant's own orders, in the chosen status or in every status")
    void getRestaurantOrderPageFiltersByStatus(OrderStatus status, String expected, String reason)
    {
        long customerId = customer();
        long restaurantId = restaurant("Listed", true);
        long managerId = restaurantManager("manager@example.test", restaurantId);
        Map<OrderStatus, Long> orderIds = new EnumMap<>(OrderStatus.class);
        for (OrderStatus orderStatus : OrderStatus.values())
        {
            orderIds.put(orderStatus, orderIn(restaurantId, customerId, orderStatus, null));
        }
        orderIn(restaurant("Other", true), customerId, OrderStatus.PLACED, null);

        List<Long> listed = orders.getRestaurantOrders(managerId, status, 1, 50).items().stream()
                .map(RestaurantOrderDTO::id).toList();

        assertThat(listed,
                is(Stream.of(expected.split(" ")).map(name -> orderIds.get(OrderStatus.valueOf(name))).toList()));
    }

    @ParameterizedTest(name = "[{index}] {2}")
    @CsvFileSource(resources = "/testcases/order/order-service/get-delivery-agent-orders-by-view.csv", numLinesToSkip = 1)
    @DisplayName("Get delivery agent order page - each view holds exactly its orders and never another agent's")
    void getDeliveryAgentOrderPageShowsTheView(DeliveryAgentOrderView view, String expected, String reason)
    {
        long customerId = customer();
        long restaurantId = restaurant("Listed", true);
        long agentId = deliveryAgent("me");
        long otherAgentId = deliveryAgent("other");
        // Each order is labelled by who has taken it and its status.
        Map<String, Long> orderIds = new HashMap<>();
        for (String label : List.of("NONE:PLACED", "NONE:READY", "ME:READY", "ME:PICKED_UP", "ME:DELIVERED",
                "OTHER:READY", "OTHER:PICKED_UP", "OTHER:DELIVERED"))
        {
            String[] parts = label.split(":");
            orderIds.put(label, orderIn(restaurantId, customerId, OrderStatus.valueOf(parts[1]),
                    assignedAgent(parts[0], agentId, otherAgentId)));
        }

        List<Long> listed = orders.getDeliveryAgentOrders(agentId, view, 1, 50).items().stream()
                .map(DeliveryAgentOrderDTO::id).toList();

        assertThat(listed, is(Stream.of(expected.split(" ")).map(orderIds::get).toList()));
    }

    @ParameterizedTest(name = "[{index}] {3}")
    @CsvFileSource(resources = "/testcases/order/order-service/get-order-pages-statement-count.csv", numLinesToSkip = 1)
    @DisplayName("Get order pages - runs the same number of SQL statements however many orders the page holds")
    void getOrderPagesRunTheSameStatementsHoweverManyOrders(OrderList list, int fewOrders, int manyOrders,
            String reason)
    {
        PagedList pagedList = pagedList(list);

        pagedList.orders().add(fewOrders, pagedList.status());
        long fewStatements = countStatements(entityManagerFactory, () -> listedPage(list, pagedList.userId(), 1, 50));
        pagedList.orders().add(manyOrders - fewOrders, pagedList.status());
        long manyStatements = countStatements(entityManagerFactory, () -> listedPage(list, pagedList.userId(), 1, 50));

        assertThat(manyStatements, is(fewStatements));
        assertThat(listedPage(list, pagedList.userId(), 1, 50).items(), is(pagedList.orders().expected(list)));
    }

    private void assertPageWindow(OrderList list, int orderCount, int page, int size, int expected)
    {
        PagedList pagedList = pagedList(list);
        pagedList.orders().add(orderCount, pagedList.status());
        List<ListedOrder> all = pagedList.orders().expected(list);

        PageDTO<ListedOrder> result = listedPage(list, pagedList.userId(), page, size);

        int from = Math.min((page - 1) * size, orderCount);
        assertThat(result.items(), is(all.subList(from, Math.min(from + size, orderCount))));
        assertThat(result.items().size(), is(expected));
        assertThat(result.page(), is(page));
        assertThat(result.size(), is(size));
        assertThat(result.totalItems(), is((long) orderCount));
        assertThat(result.totalPages(), is((orderCount + size - 1) / size));
    }

    // A list's account, with orders that the list shows in the status they are
    // added in: the delivery agent's delivered orders, and Ready orders for the
    // others. A restaurant's list holds only its own orders. The other lists
    // spread theirs over two restaurants, so a restaurant loaded per order would
    // add a statement to the longer page.
    private PagedList pagedList(OrderList list)
    {
        long restaurantId = restaurant("Listed", true);
        long customerId = customer();
        long agentId = deliveryAgent("me");
        Map<Long, String> restaurants = new LinkedHashMap<>();
        restaurants.put(restaurantId, "Listed");
        if (list != OrderList.RESTAURANT)
        {
            restaurants.put(restaurant("Other", true), "Other");
        }
        long userId = switch (list)
        {
            case RESTAURANT -> restaurantManager("manager@example.test", restaurantId);
            case CUSTOMER -> customerId;
            case DELIVERY_AGENT -> agentId;
        };
        OrderStatus status = list == OrderList.DELIVERY_AGENT ? OrderStatus.DELIVERED : OrderStatus.READY;
        return new PagedList(userId, new ListedOrders(restaurants, customerId, agentId), status);
    }

    private record PagedList(long userId, ListedOrders orders, OrderStatus status)
    {
    }

    private long orderIn(long restaurantId, long customerId, OrderStatus status, Long agentId)
    {
        long orderId = orderAt(restaurantId, customerId, "50.00",
                new EnumMap<>(Map.of(OrderStatus.PLACED, NOW.minus(Duration.ofHours(1)))));
        setOrder(orderId, status.name(), agentId);
        return orderId;
    }

    @ParameterizedTest(name = "[{index}] {3}")
    @CsvFileSource(resources = "/testcases/order/order-service/deliver-scale-choice.csv", numLinesToSkip = 1)
    @DisplayName("Deliver - stores the amounts from the restaurant's own scale, or else the highest sales tier its sales reach")
    void deliverChoosesTheScale(boolean hasOwnScale, String sales, Scale expected, String reason)
    {
        long restaurantId = restaurant("Requested", true);
        long customerId = customer();
        addSecondTier();
        if (hasOwnScale)
        {
            commissions.saveRestaurantScale(restaurantId, ownScale());
        }
        if (new BigDecimal(sales).signum() > 0)
        {
            deliveredAt(restaurantId, customerId, sales, NOW.minus(Duration.ofDays(1)));
        }

        long orderId = deliver(restaurantId, customerId, "125.00", "me");

        assertThat(amounts(orderId), is(expected.amounts));
    }

    @ParameterizedTest(name = "[{index}] {3}")
    @CsvFileSource(resources = "/testcases/order/order-service/deliver-sales-window.csv", numLinesToSkip = 1)
    @DisplayName("Deliver - counts the orders delivered in the 30 days before the delivery towards the sales, both edges included")
    void deliverCountsSalesInThe30DaysBefore(WindowEdge edge, long offsetMicros, Scale expected, String reason)
    {
        long restaurantId = restaurant("Requested", true);
        long customerId = customer();
        addSecondTier();
        Instant edgeTime = edge == WindowEdge.START ? NOW.minus(Duration.ofDays(30)) : NOW;
        deliveredAt(restaurantId, customerId, "1000.00", edgeTime.plus(offsetMicros, ChronoUnit.MICROS));

        long orderId = deliver(restaurantId, customerId, "125.00", "me");

        assertThat(amounts(orderId), is(expected.amounts));
    }

    @ParameterizedTest(name = "[{index}] {3}")
    @CsvFileSource(resources = "/testcases/order/order-service/deliver-amounts.csv", numLinesToSkip = 1, nullValues = "NULL")
    @DisplayName("Change status - only the move to Delivered stores a commission and a service fee")
    void onlyDeliveryStoresAmounts(OrderStatus currentStatus, OrderStatus nextStatus, Scale expected, String reason)
    {
        long restaurantId = restaurant("Requested", true);
        long restaurantManagerId = restaurantManager("restaurant@example.test", restaurantId);
        long agentId = deliveryAgent("me");
        long orderId = placeOrder(restaurantId, customer(), "125.00");
        if (currentStatus != null)
        {
            setOrder(orderId, currentStatus.name(), agentId);
            switch (nextStatus)
            {
                case PICKED_UP -> orders.updateDeliveryAgentOrder(agentId, orderId,
                        new UpdateDeliveryAgentOrderDTO(DeliveryAction.PICK_UP));
                case DELIVERED -> orders.updateDeliveryAgentOrder(agentId, orderId,
                        new UpdateDeliveryAgentOrderDTO(DeliveryAction.DELIVER));
                default -> orders.updateRestaurantOrderStatus(restaurantManagerId, orderId,
                        new UpdateRestaurantOrderStatusDTO(nextStatus));
            }
        }

        assertThat(readStatus(orderId), is(nextStatus.name()));
        assertThat(amounts(orderId), is(expected.amounts));
    }

    @Test
    @DisplayName("Deliver - rejected orders and orders that aren't delivered don't count towards the sales")
    void deliverCountsOnlyDeliveredOrders()
    {
        long restaurantId = restaurant("Requested", true);
        long customerId = customer();
        addSecondTier();
        Instant placedAt = NOW.minus(Duration.ofDays(1));
        orderAt(restaurantId, customerId, "1000.00",
                new EnumMap<>(Map.of(OrderStatus.PLACED, placedAt, OrderStatus.REJECTED, placedAt.plusSeconds(60))));
        orderAt(restaurantId, customerId, "1000.00",
                new EnumMap<>(Map.of(OrderStatus.PLACED, placedAt, OrderStatus.ACCEPTED, placedAt.plusSeconds(60),
                        OrderStatus.READY, placedAt.plusSeconds(120), OrderStatus.PICKED_UP,
                        placedAt.plusSeconds(180))));

        long orderId = deliver(restaurantId, customerId, "125.00", "me");

        assertThat(amounts(orderId), is(Scale.DEFAULT.amounts));
    }

    @Test
    @DisplayName("Deliver - the order being delivered doesn't count towards its own sales")
    void deliverLeavesTheOrderOutOfItsOwnSales()
    {
        long restaurantId = restaurant("Requested", true);
        addSecondTier();

        long orderId = deliver(restaurantId, customer(), "1000.00", "me");

        // The default scale gives 38.00 on 800.00 DKK excluding VAT. The second tier
        // would give 24.00 and 4.00.
        assertThat(amounts(orderId),
                is(Map.of("commission", (Object) new BigDecimal("38.00"), "service_fee", new BigDecimal("5.00"))));
    }

    @Test
    @DisplayName("Deliver - changing a tier, replacing a restaurant's own scale and removing it don't change amounts already stored")
    void storedAmountsNeverChange()
    {
        long restaurantId = restaurant("Requested", true);
        commissions.saveRestaurantScale(restaurantId, ownScale());
        long orderId = deliver(restaurantId, customer(), "125.00", "me");

        commissions.replaceTiers(new ReplaceSalesTiersDTO(List.of(tier("0.00", scale("9.00", "0.00:10.00")))));
        commissions.saveRestaurantScale(restaurantId, scale("8.00", "0.00:9.00"));
        assertThat(amounts(orderId), is(Scale.OWN.amounts));
        commissions.removeRestaurantScale(restaurantId);

        assertThat(amounts(orderId), is(Scale.OWN.amounts));
    }

    @Test
    @DisplayName("Deliver - an order placed before its restaurant's own scale is removed gets the sales tiers")
    void deliverAfterTheOwnScaleIsRemovedUsesTheTiers()
    {
        long restaurantId = restaurant("Requested", true);
        long agentId = deliveryAgent("me");
        commissions.saveRestaurantScale(restaurantId, ownScale());
        long orderId = placeOrder(restaurantId, customer(), "125.00");
        setOrder(orderId, OrderStatus.PICKED_UP.name(), agentId);

        commissions.removeRestaurantScale(restaurantId);
        orders.updateDeliveryAgentOrder(agentId, orderId, new UpdateDeliveryAgentOrderDTO(DeliveryAction.DELIVER));

        assertThat(amounts(orderId), is(Scale.DEFAULT.amounts));
    }

    // Adds a second tier from 1,000.00 DKK of sales after the default scale.
    private void addSecondTier()
    {
        commissions.replaceTiers(new ReplaceSalesTiersDTO(List.of(tier("0.00", scale("5.00", DEFAULT_BRACKETS)),
                tier(SECOND_TIER_MINIMUM, scale("4.00", "0.00:3.00")))));
    }

    private static SaveCommissionScaleDTO ownScale()
    {
        return scale("2.00", "0.00:1.00");
    }

    private void deliveredAt(long restaurantId, long customerId, String total, Instant deliveredAt)
    {
        orderAt(restaurantId, customerId, total, new EnumMap<>(Map.of(OrderStatus.PLACED,
                deliveredAt.minus(Duration.ofHours(1)), OrderStatus.DELIVERED, deliveredAt)));
    }

    // Places an order with the given total and delivers it through the delivery
    // agent's move.
    private long deliver(long restaurantId, long customerId, String total, String agentName)
    {
        long agentId = deliveryAgent(agentName);
        long orderId = placeOrder(restaurantId, customerId, total);
        setOrder(orderId, OrderStatus.PICKED_UP.name(), agentId);
        orders.updateDeliveryAgentOrder(agentId, orderId, new UpdateDeliveryAgentOrderDTO(DeliveryAction.DELIVER));
        return orderId;
    }

    private long placeOrder(long restaurantId, long customerId, String total)
    {
        long itemId = item(menu(restaurantId, "Lunch", true), "Meal", total);
        return orders.place(customerId, placeOrder(List.of(new PlaceOrderDTO.OrderLine(itemId, 1)), "tok_visa")).id();
    }

    private Map<String, Object> amounts(long orderId)
    {
        return jdbc.queryForMap("SELECT commission, service_fee FROM orders WHERE id = ?", orderId);
    }

    private static Long assignedAgent(String assignedTo, long agentId, long otherAgentId)
    {
        return switch (assignedTo)
        {
            case "ME" -> agentId;
            case "OTHER" -> otherAgentId;
            default -> null;
        };
    }

    // The fields each list reads from the order's associations, with null for the
    // fields a list doesn't show.
    private List<ListedOrder> listed(OrderList list, long userId)
    {
        return switch (list)
        {
            case RESTAURANT -> orders.getRestaurantOrders(userId).stream().map(OrderServiceTest::listed).toList();
            case CUSTOMER -> orders.getCustomerOrders(userId).stream().map(OrderServiceTest::listed).toList();
            case DELIVERY_AGENT ->
                orders.getDeliveryAgentOrders(userId).stream().map(OrderServiceTest::listed).toList();
        };
    }

    // The paged lists read the same fields. The delivery agent's page is their
    // delivered orders.
    private PageDTO<ListedOrder> listedPage(OrderList list, long userId, int page, int size)
    {
        return switch (list)
        {
            case RESTAURANT -> listed(orders.getRestaurantOrders(userId, null, page, size), OrderServiceTest::listed);
            case CUSTOMER -> listed(orders.getCustomerOrders(userId, page, size), OrderServiceTest::listed);
            case DELIVERY_AGENT ->
                listed(orders.getDeliveryAgentOrders(userId, DeliveryAgentOrderView.DELIVERED, page, size),
                        OrderServiceTest::listed);
        };
    }

    private static <T> PageDTO<ListedOrder> listed(PageDTO<T> page, Function<T, ListedOrder> read)
    {
        return new PageDTO<>(page.items().stream().map(read).toList(), page.page(), page.size(), page.totalItems(),
                page.totalPages());
    }

    private static ListedOrder listed(RestaurantOrderDTO order)
    {
        return new ListedOrder(order.id(), order.placedAt(), null, null, lineNames(order.lines()));
    }

    private static ListedOrder listed(CustomerOrderSummaryDTO order)
    {
        return new ListedOrder(order.id(), null, null, order.deliveryAddress(), null);
    }

    private static ListedOrder listed(DeliveryAgentOrderDTO order)
    {
        return new ListedOrder(order.id(), null, order.restaurantName(), order.deliveryAddress(),
                lineNames(order.lines()));
    }

    private static List<String> lineNames(List<OrderLineDTO> lines)
    {
        return lines.stream().map(OrderLineDTO::name).toList();
    }

    enum OrderList
    {
        RESTAURANT, CUSTOMER, DELIVERY_AGENT
    }

    private record ListedOrder(Long id, Instant placedAt, String restaurantName, DeliveryAddressDTO deliveryAddress,
            List<String> lineNames)
    {
    }

    // Orders that all three lists show: placed by the customer at the given
    // restaurants in turn, and every second one assigned to the delivery agent,
    // the others Ready without a delivery agent. Each has 2 order lines, added in
    // an order that differs from their names' alphabetical order.
    private class ListedOrders
    {
        private static final DeliveryAddressDTO ADDRESS = new DeliveryAddressDTO("Test Street 10", "1165", "Copenhagen",
                "Denmark");
        private static final List<String> LINE_NAMES = List.of("Fries", "Burger");

        private final List<Long> restaurantIds;
        private final Map<Long, String> restaurantNames;
        private final long customerId;
        private final long agentId;
        private final Map<Long, List<Long>> itemIds = new HashMap<>();
        private final Map<Long, PlacedOrder> placed = new LinkedHashMap<>();

        ListedOrders(Map<Long, String> restaurantNames, long customerId, long agentId)
        {
            this.restaurantIds = List.copyOf(restaurantNames.keySet());
            this.restaurantNames = restaurantNames;
            this.customerId = customerId;
            this.agentId = agentId;
            for (long restaurantId : restaurantIds)
            {
                long menuId = menu(restaurantId, "Lunch", true);
                itemIds.put(restaurantId, LINE_NAMES.stream().map(name -> item(menuId, name, "25.00")).toList());
            }
        }

        void add(int count)
        {
            for (int i = 0; i < count; i++)
            {
                add(placed.size() % 2 == 1 ? OrderStatus.PICKED_UP : OrderStatus.READY);
            }
        }

        // Adds orders in one status. A Ready order stays without a delivery agent,
        // and an order in a later status is the delivery agent's.
        void add(int count, OrderStatus status)
        {
            for (int i = 0; i < count; i++)
            {
                add(status);
            }
        }

        private void add(OrderStatus status)
        {
            long restaurantId = restaurantIds.get(placed.size() % restaurantIds.size());
            Instant placedAt = NOW.minus(Duration.ofHours(1)).plusSeconds(placed.size());
            long orderId = orderAt(restaurantId, customerId, "50.00", new EnumMap<>(
                    Map.of(OrderStatus.PLACED, placedAt, OrderStatus.READY, placedAt.plus(Duration.ofMinutes(10)))));
            for (int line = 0; line < LINE_NAMES.size(); line++)
            {
                jdbc.update("""
                        INSERT INTO order_lines (order_id, menu_item_id, name, unit_price, quantity)
                        VALUES (?, ?, ?, 25.00, 1)
                        """, orderId, itemIds.get(restaurantId).get(line), LINE_NAMES.get(line));
            }
            if (status != OrderStatus.READY)
            {
                setOrder(orderId, status.name(), agentId);
            }
            placed.put(orderId, new PlacedOrder(placedAt, restaurantNames.get(restaurantId)));
        }

        List<ListedOrder> expected(OrderList list)
        {
            return placed.entrySet().stream().sorted(Map.Entry.<Long, PlacedOrder>comparingByKey().reversed())
                    .map(order -> switch (list)
                    {
                        case RESTAURANT ->
                            new ListedOrder(order.getKey(), order.getValue().placedAt(), null, null, LINE_NAMES);
                        case CUSTOMER -> new ListedOrder(order.getKey(), null, null, ADDRESS, null);
                        case DELIVERY_AGENT -> new ListedOrder(order.getKey(), null, order.getValue().restaurantName(),
                                ADDRESS, LINE_NAMES);
                    }).toList();
        }
    }

    private record PlacedOrder(Instant placedAt, String restaurantName)
    {
    }

    private static List<String> append(List<String> history, String status)
    {
        return Stream.concat(history.stream(), Stream.of(status)).toList();
    }

    private long order(long customerId, long restaurantId)
    {
        long itemId = item(menu(restaurantId, "Lunch", true), "Meal", true);
        return orders.place(customerId, placeOrder(List.of(new PlaceOrderDTO.OrderLine(itemId, 1)), "tok_visa")).id();
    }

    // A complete default address on the customer's profile, which is also one of
    // their saved delivery addresses.
    private long completeDefaultAddress(long customerId)
    {
        long postalCodeId = jdbc.queryForObject("""
                INSERT INTO postal_codes (code, city, country) VALUES ('2800', 'Kongens Lyngby', 'Denmark')
                RETURNING id
                """, Long.class);
        long addressId = jdbc.queryForObject(
                "INSERT INTO addresses (street, postal_code_id, is_default) VALUES ('Old Street 1', ?, true) RETURNING id",
                Long.class, postalCodeId);
        jdbc.update("UPDATE user_profiles SET address_id = ? WHERE id = (SELECT profile_id FROM users WHERE id = ?)",
                addressId, customerId);
        return addressId;
    }

    private String defaultCity(long customerId)
    {
        return jdbc.queryForObject("""
                SELECT pc.city FROM users u JOIN user_profiles p ON p.id = u.profile_id
                JOIN addresses a ON a.id = p.address_id JOIN postal_codes pc ON pc.id = a.postal_code_id
                WHERE u.id = ?
                """, String.class, customerId);
    }

    private static PlaceOrderDTO placeOrder(List<PlaceOrderDTO.OrderLine> lines, String paymentToken)
    {
        return new PlaceOrderDTO(lines, new PlaceOrderDTO.DeliveryAddress("Nørregade 10", "1165", "København K"),
                paymentToken);
    }
}

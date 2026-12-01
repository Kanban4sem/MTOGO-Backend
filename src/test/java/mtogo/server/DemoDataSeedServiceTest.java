package mtogo.server;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import mtogo.config.AppProperties;
import mtogo.exceptions.BadRequestException;
import mtogo.feature.commission.domain.CommissionAmounts;
import mtogo.feature.commission.domain.CommissionService;
import mtogo.feature.commission.presentation.dto.request.ReplaceSalesTiersDTO;
import mtogo.feature.commission.presentation.dto.request.SaveCommissionScaleDTO;
import mtogo.feature.commission.presentation.dto.response.RestaurantCommissionScaleDTO;
import mtogo.feature.commission.presentation.dto.response.SalesTierDTO;
import mtogo.feature.order.data.OrderRepository;
import mtogo.feature.order.domain.OrderStatus;
import mtogo.feature.user.domain.UserSeedService;
import mtogo.feature.user.domain.UserService;
import mtogo.feature.user.presentation.dto.request.RegisterUserDTO;
import mtogo.testsupport.SharedDatabase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

// The demo profile makes the service a bean. The test properties leave the seed
// passwords blank, so starting the context seeds no demo data.
@SpringBootTest
@SharedDatabase
@ActiveProfiles("demo")
@Import(DemoDataSeedServiceTest.FixedClock.class)
@ExtendWith(OutputCaptureExtension.class)
class DemoDataSeedServiceTest
{
    // A Wednesday at 12:00 in Copenhagen, late in November.
    private static final Instant NOW = Instant.parse("2026-11-25T11:00:00Z");
    private static final ZoneId COPENHAGEN = ZoneId.of("Europe/Copenhagen");
    private static final Instant MONTH_START = Instant.parse("2026-10-31T23:00:00Z");
    private static final AppProperties.Seed ALL_PASSWORDS = new AppProperties.Seed("Customer123!", "Restaurant123!",
            "Agent123!", "Admin123!");
    private static final List<String> MIGRATED_RESTAURANTS = List.of("MTOGO Kebab", "MTOGO Bakery");
    private static final List<String> NEW_RESTAURANTS = List.of("MTOGO Pizza", "MTOGO Sushi", "MTOGO Burger",
            "MTOGO Thai", "MTOGO Indian", "MTOGO Mexican", "MTOGO Salad", "MTOGO Café");
    private static final List<String> NEW_MANAGERS = List.of("pizza@mtogo.example", "sushi@mtogo.example",
            "burger@mtogo.example", "thai@mtogo.example", "indian@mtogo.example", "mexican@mtogo.example",
            "salad@mtogo.example", "cafe@mtogo.example");

    @Autowired
    DemoDataSeedService demoData;
    @Autowired
    UserSeedService userSeeds;
    @Autowired
    UserService userService;
    @Autowired
    CommissionService commissions;
    @Autowired
    OrderRepository orders;
    @Autowired
    JdbcTemplate jdbc;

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

    // Leaves the restaurants, menus and default sales tier from the migrations.
    @BeforeEach
    void cleanDatabase()
    {
        jdbc.update("DELETE FROM order_feedback");
        jdbc.update("DELETE FROM order_status_changes");
        jdbc.update("DELETE FROM order_lines");
        jdbc.update("DELETE FROM orders");
        jdbc.update("DELETE FROM users");
        jdbc.update("DELETE FROM user_profiles");
        jdbc.update("DELETE FROM addresses");
        jdbc.update("DELETE FROM postal_codes");
        jdbc.update("DELETE FROM commission_scales WHERE restaurant_id IS NOT NULL");
        commissions.replaceTiers(new ReplaceSalesTiersDTO(List.of(tier("0.00", "5.00", bracket("0.00", "6.00"),
                bracket("100.00", "5.00"), bracket("500.00", "4.00"), bracket("1000.00", "3.00")))));
        jdbc.update(
                """
                        DELETE FROM menu_items WHERE menu_id IN (SELECT m.id FROM menus m JOIN restaurants r ON r.id = m.restaurant_id
                                                                 WHERE r.name NOT IN ('MTOGO Kebab', 'MTOGO Bakery'))
                        """);
        jdbc.update("""
                DELETE FROM menus WHERE restaurant_id IN (SELECT id FROM restaurants
                                                          WHERE name NOT IN ('MTOGO Kebab', 'MTOGO Bakery'))
                """);
        jdbc.update("DELETE FROM restaurants WHERE name NOT IN ('MTOGO Kebab', 'MTOGO Bakery')");
    }

    // The startup seeds the users right before the demo data.
    void seedOnStartup(AppProperties.Seed seedPasswords)
    {
        userSeeds.seed(seedPasswords);
        demoData.seed(seedPasswords);
    }

    long count(String sql, Object... arguments)
    {
        return jdbc.queryForObject(sql, Long.class, arguments);
    }

    List<String> newRestaurantNames()
    {
        return jdbc.queryForList("SELECT name FROM restaurants WHERE name NOT IN ('MTOGO Kebab', 'MTOGO Bakery')",
                String.class);
    }

    // expected is ACCEPT, or the seed passwords the log names as missing.
    @ParameterizedTest(name = "[{index}] {4}")
    @CsvFileSource(resources = "/testcases/server/demo-data-seed-service/seed-passwords.csv", numLinesToSkip = 1)
    @DisplayName("Seed - needs the customer and delivery-agent seed passwords, and the restaurant one for the managers")
    void seedDependsOnTheSeedPasswords(String customerPassword, String deliveryAgentPassword, String restaurantPassword,
            String expected, String reason, CapturedOutput output)
    {
        AppProperties.Seed seedPasswords = new AppProperties.Seed(password(customerPassword, "Customer123!"),
                password(restaurantPassword, "Restaurant123!"), password(deliveryAgentPassword, "Agent123!"),
                "Admin123!");

        seedOnStartup(seedPasswords);

        switch (expected)
        {
            case "ACCEPT" -> {
                assertThat(newRestaurantNames(), containsInAnyOrder(NEW_RESTAURANTS.toArray()));
                assertThat(count("SELECT count(*) FROM orders"), greaterThan(0L));
                assertThat(managerEmails(), containsInAnyOrder(NEW_MANAGERS.toArray()));
            }
            case "SEED_RESTAURANT_PASSWORD" -> {
                assertThat(newRestaurantNames(), containsInAnyOrder(NEW_RESTAURANTS.toArray()));
                assertThat(count("SELECT count(*) FROM orders"), greaterThan(0L));
                assertThat(managerEmails(), is(empty()));
                assertThat(output.getOut(), containsString(
                        "Skipped the demo restaurant managers, because SEED_RESTAURANT_PASSWORD is not set"));
            }
            default -> {
                assertThat(newRestaurantNames(), is(empty()));
                assertThat(count("SELECT count(*) FROM orders"), is(0L));
                assertThat(count("SELECT count(*) FROM users WHERE email LIKE 'customer2%' OR email LIKE 'agent2%'"),
                        is(0L));
                for (String variable : expected.split(" "))
                {
                    assertThat(output.getOut(),
                            containsString("Skipped the demo data, because " + variable + " is not set"));
                }
            }
        }
    }

    @Test
    @DisplayName("Seed - a second run adds nothing and logs that the demo data is present")
    void seedTwiceAddsNothing(CapturedOutput output)
    {
        seedOnStartup(ALL_PASSWORDS);
        List<Long> before = tableCounts();

        seedOnStartup(ALL_PASSWORDS);

        assertThat(tableCounts(), is(before));
        assertThat(output.getOut(), containsString("Skipped the demo data, because it is already present"));
    }

    @Test
    @DisplayName("Seed - one demo restaurant left over counts as the demo data being present")
    void seedDoesNotRepairPartlyDeletedDemoData()
    {
        jdbc.update("INSERT INTO restaurants (name, accepts_orders) VALUES ('MTOGO Sushi', TRUE)");

        seedOnStartup(ALL_PASSWORDS);

        assertThat(newRestaurantNames(), contains("MTOGO Sushi"));
        assertThat(count("SELECT count(*) FROM orders"), is(0L));
        assertThat(count("SELECT count(*) FROM users WHERE email = 'customer2@mtogo.example'"), is(0L));
    }

    @Test
    @DisplayName("Seed - leaves an existing user with a demo email unchanged and seeds the others")
    void seedLeavesAnExistingUserUnchanged(CapturedOutput output)
    {
        userService.register(new RegisterUserDTO("Jonas", "Tester", "pizza@mtogo.example", "Original123!",
                "Original123!", "12345678", "en", "1000", "Copenhagen", "Denmark"));
        Map<String, Object> before = jdbc.queryForMap("SELECT * FROM users WHERE email = 'pizza@mtogo.example'");

        seedOnStartup(ALL_PASSWORDS);

        assertThat(jdbc.queryForMap("SELECT * FROM users WHERE email = 'pizza@mtogo.example'"), is(before));
        assertThat(output.getOut(), containsString(
                "Skipped the seeded user pizza@mtogo.example, because a user with that email already exists"));
        assertThat(managerEmails(), hasSize(NEW_MANAGERS.size() - 1));
        assertThat(newRestaurantNames(), hasSize(NEW_RESTAURANTS.size()));
    }

    @Test
    @DisplayName("Seed - a seed password that breaks the password rules seeds nothing at all")
    void seedRollsBackOnAnInvalidPassword()
    {
        userSeeds.seed(ALL_PASSWORDS);
        List<Long> before = tableCounts();

        assertThrows(BadRequestException.class,
                () -> demoData.seed(new AppProperties.Seed("Customer123!", "short", "Agent123!", "Admin123!")));

        assertThat(tableCounts(), is(before));
        assertThat(newRestaurantNames(), is(empty()));
    }

    @Test
    @DisplayName("Seed - leaves the sales tiers an admin has set unchanged")
    void seedKeepsTheAdminsSalesTiers()
    {
        commissions.replaceTiers(new ReplaceSalesTiersDTO(List.of(tier("0.00", "6.00", bracket("0.00", "7.00")),
                tier("50000.00", "2.00", bracket("0.00", "3.00")))));
        List<SalesTierDTO> before = commissions.getAll().tiers();

        seedOnStartup(ALL_PASSWORDS);

        assertThat(commissions.getAll().tiers(), is(before));
    }

    @Test
    @DisplayName("Seed - a user with a demo delivery agent's email and another role delivers no demo order")
    void seedLeavesAUserWithAnotherRoleOutOfTheOrders()
    {
        userService.register(new RegisterUserDTO("Maja", "Tester", "agent3@mtogo.example", "Original123!",
                "Original123!", "12345678", "en", "1000", "Copenhagen", "Denmark"));

        seedOnStartup(ALL_PASSWORDS);

        assertThat(count("""
                SELECT count(*) FROM orders o JOIN users u ON u.id = o.delivery_agent_id
                JOIN roles r ON r.id = u.role_id
                WHERE r.name <> 'DELIVERY_AGENT'
                """), is(0L));
        assertThat(count("SELECT count(DISTINCT delivery_agent_id) FROM orders WHERE status = 'DELIVERED'"), is(7L));
    }

    @Test
    @DisplayName("Commission - counts a restaurant's deliveries from before the demo data towards its sales")
    void seedCountsEarlierDeliveriesTowardsTheSales()
    {
        userSeeds.seed(ALL_PASSWORDS);
        long earlierOrderId = deliveredOrderAtKebab("25000.00", NOW.minus(Duration.ofDays(10)));

        demoData.seed(ALL_PASSWORDS);

        assertCommissionOfEveryDemoDelivery(earlierOrderId);
        assertThat("MTOGO Kebab delivers in the 20,000 DKK sales tier after the earlier delivery", count("""
                SELECT count(*) FROM orders o JOIN restaurants r ON r.id = o.restaurant_id
                WHERE r.name = 'MTOGO Kebab' AND o.status = 'DELIVERED' AND o.service_fee = 4.00 AND o.id <> ?
                """, earlierOrderId), greaterThan(0L));
    }

    // One seeding takes several seconds, so the scenarios that only read the seeded
    // data are the dynamic tests of one test, which seeds the data they need.
    @TestFactory
    @DisplayName("Seed - seeds the demo data")
    Stream<DynamicTest> seedsTheDemoData()
    {
        seedOnStartup(ALL_PASSWORDS);

        return Stream.of(
                dynamicTest(
                        "Restaurants - at least 10 with menus, one that doesn't accept orders and one without orders",
                        this::seedsTheRestaurants),
                dynamicTest("Orders over time - an order in every 24 hours of the last 365 days, from 10:00 to 23:00",
                        this::placesOrdersEveryDay),
                dynamicTest("Orders over time - each longer dashboard period has more orders placed than a shorter one",
                        this::placesMoreOrdersInLongerPeriods),
                dynamicTest(
                        "Statuses - open orders in each open status, an unassigned order, delivered and rejected orders",
                        this::seedsOrdersInEveryStatus),
                dynamicTest("Delivered orders - a time for every step, within each step's range",
                        this::timesEveryStepOfADeliveredOrder),
                dynamicTest("Order lines - from one restaurant's menu, 1 to 3 of each, adding up to the order total",
                        this::seedsOrderLinesFromTheMenu),
                dynamicTest(
                        "Commission - every delivered order has the amounts of its delivery, also with the restaurant's own scale",
                        this::recordsTheCommissionOfEachDelivery),
                dynamicTest("Sales tiers - adds the 20,000 DKK tier next to the default one", this::addsTheSalesTier),
                dynamicTest("Users - 25 customers, 8 delivery agents and 10 restaurant managers, all taking part",
                        this::seedsTheUsers),
                dynamicTest("Users - one delivery agent has delivered nothing in the current month",
                        this::leavesOneDeliveryAgentWithoutDeliveriesThisMonth),
                dynamicTest("Feedback - on about 40% of the delivered orders, rated mostly 4 to 6",
                        this::seedsFeedback),
                dynamicTest("Order notifications - status changes older than one day are read, newer ones unread",
                        this::marksOldStatusChangesRead));
    }

    private List<String> managerEmails()
    {
        return jdbc.queryForList("""
                SELECT u.email FROM users u JOIN restaurants r ON r.id = u.restaurant_id
                WHERE r.name NOT IN ('MTOGO Kebab', 'MTOGO Bakery')
                """, String.class);
    }

    private List<Long> tableCounts()
    {
        return Stream.of("SELECT count(*) FROM restaurants", "SELECT count(*) FROM menus",
                "SELECT count(*) FROM menu_items", "SELECT count(*) FROM users", "SELECT count(*) FROM orders",
                "SELECT count(*) FROM order_lines", "SELECT count(*) FROM order_status_changes",
                "SELECT count(*) FROM order_feedback", "SELECT count(*) FROM commission_scales").map(this::count)
                .toList();
    }

    // A delivery at MTOGO Kebab from before the demo data, placed an hour before it
    // was delivered.
    private long deliveredOrderAtKebab(String total, Instant deliveredAt)
    {
        long postalCodeId = jdbc.queryForObject(
                "INSERT INTO postal_codes (code, city, country) VALUES ('1050', 'København K', 'Denmark') RETURNING id",
                Long.class);
        long addressId = jdbc.queryForObject(
                "INSERT INTO addresses (street, postal_code_id, is_default) VALUES ('Bredgade 1', ?, false) RETURNING id",
                Long.class, postalCodeId);
        long orderId = jdbc.queryForObject("""
                INSERT INTO orders (customer_id, restaurant_id, delivery_address_id, channel, total, status,
                    commission, service_fee)
                VALUES ((SELECT id FROM users WHERE email = 'customer@mtogo.example'),
                        (SELECT id FROM restaurants WHERE name = 'MTOGO Kebab'), ?, 'WEBSITE', ?, 'DELIVERED', 0, 0)
                RETURNING id
                """, Long.class, addressId, new BigDecimal(total));
        jdbc.update("INSERT INTO order_status_changes (order_id, status, changed_at) VALUES (?, 'PLACED', ?)", orderId,
                Timestamp.from(deliveredAt.minus(Duration.ofHours(1))));
        jdbc.update("INSERT INTO order_status_changes (order_id, status, changed_at) VALUES (?, 'DELIVERED', ?)",
                orderId, Timestamp.from(deliveredAt));
        return orderId;
    }

    // UNSET is what an unset variable binds to, BLANK a variable set to spaces.
    private static String password(String state, String password)
    {
        return switch (state)
        {
            case "UNSET" -> "";
            case "BLANK" -> "   ";
            default -> password;
        };
    }

    // The scenarios of seedsTheDemoData.
    private void seedsTheRestaurants()
    {
        List<Map<String, Object>> restaurants = jdbc.queryForList("""
                SELECT r.name, r.accepts_orders,
                       (SELECT count(*) FROM menu_items i JOIN menus m ON m.id = i.menu_id
                        WHERE m.restaurant_id = r.id AND m.is_active AND i.is_available) AS items,
                       (SELECT count(*) FROM orders o WHERE o.restaurant_id = r.id) AS orders
                FROM restaurants r
                """);

        assertThat(restaurants, hasSize(greaterThanOrEqualTo(10)));
        List<String> names = restaurants.stream().map(row -> (String) row.get("name")).toList();
        assertThat(names, hasItems(MIGRATED_RESTAURANTS.toArray(String[]::new)));
        assertThat(names, hasItems(NEW_RESTAURANTS.toArray(String[]::new)));
        for (Map<String, Object> restaurant : restaurants)
        {
            long items = (Long) restaurant.get("items");
            assertThat(restaurant.get("name") + " has a menu", items, greaterThan(0L));
            if (NEW_RESTAURANTS.contains(restaurant.get("name")))
            {
                assertThat(restaurant.get("name") + " has 5 to 10 menu items", items,
                        is(both(greaterThanOrEqualTo(5L)).and(lessThanOrEqualTo(10L))));
            }
        }
        assertThat(restaurants.stream().filter(row -> !(Boolean) row.get("accepts_orders")).map(row -> row.get("name"))
                .toList(), contains("MTOGO Café"));
        assertThat(count("""
                SELECT count(*) FROM orders o JOIN restaurants r ON r.id = o.restaurant_id
                WHERE r.name = 'MTOGO Café'
                """), greaterThan(0L));
        assertThat(
                restaurants.stream().filter(row -> (Long) row.get("orders") == 0).map(row -> row.get("name")).toList(),
                contains("MTOGO Salad"));
    }

    private void placesOrdersEveryDay()
    {
        List<Instant> placements = statusTimes(OrderStatus.PLACED);
        Instant from = NOW.minus(Duration.ofDays(365));

        assertThat(placements, hasSize(both(greaterThan(2_000)).and(lessThan(3_000))));
        List<Instant> edges = new ArrayList<>(List.of(from));
        edges.addAll(placements);
        edges.add(NOW);
        for (int i = 1; i < edges.size(); i++)
        {
            assertThat("No 24 hours without an order after " + edges.get(i - 1),
                    Duration.between(edges.get(i - 1), edges.get(i)), lessThan(Duration.ofHours(24)));
        }
        for (Instant placedAt : placements)
        {
            LocalTime time = placedAt.atZone(COPENHAGEN).toLocalTime();
            assertThat(placedAt + " is after 10:00", time, greaterThanOrEqualTo(LocalTime.of(10, 0)));
            assertThat(placedAt + " is before 23:00", time, lessThan(LocalTime.of(23, 0)));
        }
        long lastHalfYear = placements.stream().filter(time -> time.isAfter(NOW.minus(Duration.ofDays(182)))).count();
        assertThat("More orders in recent months", lastHalfYear, greaterThan(placements.size() - lastHalfYear));
        assertThat(jdbc.queryForList("SELECT DISTINCT channel FROM orders", String.class),
                containsInAnyOrder("WEBSITE", "APP", "TELEPHONE"));
    }

    // The dashboard counts the orders placed from now back days × 24 hours.
    private void placesMoreOrdersInLongerPeriods()
    {
        List<Instant> placements = statusTimes(OrderStatus.PLACED);
        long placedInShorterPeriod = 0;
        for (int days = 1; days <= 365; days++)
        {
            Instant from = NOW.minus(Duration.ofDays(days));
            long placed = placements.stream().filter(placedAt -> !placedAt.isBefore(from)).count();
            assertThat("Orders placed in the last " + days + " days", placed, greaterThan(placedInShorterPeriod));
            placedInShorterPeriod = placed;
        }
    }

    private void seedsOrdersInEveryStatus()
    {
        for (OrderStatus status : OrderStatus.values())
        {
            assertThat("Orders in " + status, count("SELECT count(*) FROM orders WHERE status = ?", status.name()),
                    greaterThan(0L));
        }
        long open = count("SELECT count(*) FROM orders WHERE status IN ('PLACED', 'ACCEPTED', 'READY', 'PICKED_UP')");
        assertThat(open, is(both(greaterThanOrEqualTo(8L)).and(lessThanOrEqualTo(12L))));
        assertThat(count("SELECT count(*) FROM orders WHERE status = 'READY' AND delivery_agent_id IS NULL"),
                greaterThan(0L));
        assertThat("Every picked-up or delivered order has a delivery agent", count("""
                SELECT count(*) FROM orders
                WHERE status IN ('PICKED_UP', 'DELIVERED') AND delivery_agent_id IS NULL
                """), is(0L));
        assertThat("Placed and accepted orders have no delivery agent", count("""
                SELECT count(*) FROM orders
                WHERE status IN ('PLACED', 'ACCEPTED') AND delivery_agent_id IS NOT NULL
                """), is(0L));
        double rejectedShare = (double) count("SELECT count(*) FROM orders WHERE status = 'REJECTED'")
                / count("SELECT count(*) FROM orders");
        assertThat(rejectedShare, is(both(greaterThan(0.03)).and(lessThan(0.07))));
        assertThat("A rejected order is only placed and rejected, without a delivery agent", count("""
                SELECT count(*) FROM orders o
                WHERE o.status = 'REJECTED'
                  AND (o.delivery_agent_id IS NOT NULL
                       OR (SELECT string_agg(c.status, ',' ORDER BY c.changed_at) FROM order_status_changes c
                           WHERE c.order_id = o.id) <> 'PLACED,REJECTED')
                """), is(0L));
    }

    private void timesEveryStepOfADeliveredOrder()
    {
        Map<Long, Map<OrderStatus, Instant>> deliveredOrders = deliveredOrderTimes();

        assertThat(deliveredOrders.size(), greaterThan(2_000));
        for (Map.Entry<Long, Map<OrderStatus, Instant>> order : deliveredOrders.entrySet())
        {
            Map<OrderStatus, Instant> times = order.getValue();
            assertThat("Order " + order.getKey() + " has all five status changes", times.keySet(),
                    containsInAnyOrder(OrderStatus.PLACED, OrderStatus.ACCEPTED, OrderStatus.READY,
                            OrderStatus.PICKED_UP, OrderStatus.DELIVERED));
            assertStep(order.getKey(), "acceptance", times.get(OrderStatus.PLACED), times.get(OrderStatus.ACCEPTED), 1,
                    5);
            assertStep(order.getKey(), "preparation", times.get(OrderStatus.ACCEPTED), times.get(OrderStatus.READY), 10,
                    30);
            assertStep(order.getKey(), "pickup", times.get(OrderStatus.READY), times.get(OrderStatus.PICKED_UP), 2, 15);
            assertStep(order.getKey(), "transit", times.get(OrderStatus.PICKED_UP), times.get(OrderStatus.DELIVERED),
                    10, 35);
            assertThat(times.get(OrderStatus.DELIVERED), lessThanOrEqualTo(NOW));
        }
        assertThat("Some orders are delivered at or after 22:00",
                deliveredOrders.values().stream()
                        .map(times -> times.get(OrderStatus.DELIVERED).atZone(COPENHAGEN).toLocalTime())
                        .filter(time -> !time.isBefore(LocalTime.of(22, 0))).count(),
                greaterThan(0L));
    }

    private void seedsOrderLinesFromTheMenu()
    {
        assertThat("Orders without lines", count(
                "SELECT count(*) FROM orders o WHERE NOT EXISTS (SELECT 1 FROM order_lines l WHERE l.order_id = o.id)"),
                is(0L));
        assertThat("Lines with a quantity outside 1 to 3",
                count("SELECT count(*) FROM order_lines WHERE quantity NOT BETWEEN 1 AND 3"), is(0L));
        assertThat("Lines from another restaurant's menu, or with another name or price", count("""
                SELECT count(*) FROM order_lines l
                JOIN orders o ON o.id = l.order_id
                JOIN menu_items i ON i.id = l.menu_item_id JOIN menus m ON m.id = i.menu_id
                WHERE m.restaurant_id <> o.restaurant_id OR l.name <> i.name OR l.unit_price <> i.price
                """), is(0L));
        assertThat("Orders whose total isn't the sum of their lines", count("""
                SELECT count(*) FROM orders o
                WHERE o.total <> (SELECT sum(l.unit_price * l.quantity) FROM order_lines l WHERE l.order_id = o.id)
                """), is(0L));
        assertThat("Delivery addresses outside the Copenhagen area", count("""
                SELECT count(*) FROM orders o JOIN addresses a ON a.id = o.delivery_address_id
                JOIN postal_codes pc ON pc.id = a.postal_code_id
                WHERE a.street IS NULL OR pc.country <> 'Denmark' OR pc.code NOT BETWEEN '1000' AND '2999'
                """), is(0L));
    }

    private void recordsTheCommissionOfEachDelivery()
    {
        List<Map<String, Object>> delivered = assertCommissionOfEveryDemoDelivery(0);
        assertThat("The restaurant with its own scale pays its own service fee",
                delivered.stream().filter(order -> order.get("name").equals("MTOGO Pizza"))
                        .map(order -> order.get("service_fee")).distinct().toList(),
                contains(new BigDecimal("3.00")));
    }

    // Every delivered order but the given one has the commission and service fee of
    // its delivery, with its restaurant's sales in the 30 days before.
    private List<Map<String, Object>> assertCommissionOfEveryDemoDelivery(long otherOrderId)
    {
        List<Map<String, Object>> delivered = jdbc.queryForList("""
                SELECT o.restaurant_id, o.total, o.commission, o.service_fee, r.name, c.changed_at
                FROM orders o JOIN restaurants r ON r.id = o.restaurant_id
                JOIN order_status_changes c ON c.order_id = o.id AND c.status = 'DELIVERED'
                WHERE o.status = 'DELIVERED' AND o.id <> ?
                """, otherOrderId);
        for (Map<String, Object> order : delivered)
        {
            Long restaurantId = (Long) order.get("restaurant_id");
            BigDecimal total = (BigDecimal) order.get("total");
            Instant deliveredAt = ((Timestamp) order.get("changed_at")).toInstant();
            // The sum includes the order itself, which doesn't count towards its own sales.
            BigDecimal sales = orders
                    .sumSalesDeliveredBetween(restaurantId, deliveredAt.minus(Duration.ofDays(30)), deliveredAt)
                    .subtract(total);
            CommissionAmounts expected = commissions.calculate(restaurantId, sales, total);
            assertThat(
                    new CommissionAmounts((BigDecimal) order.get("commission"), (BigDecimal) order.get("service_fee")),
                    is(expected));
        }
        return delivered;
    }

    private void addsTheSalesTier()
    {
        assertThat(commissions.getAll().tiers().stream().map(SalesTierDTO::minimumSales).toList(),
                contains(new BigDecimal("0.00"), new BigDecimal("20000.00")));
        assertThat(
                commissions.getAll().restaurants().stream().map(RestaurantCommissionScaleDTO::restaurantName).toList(),
                contains("MTOGO Pizza"));
    }

    private void seedsTheUsers()
    {
        assertThat(roleCount("CUSTOMER"), is(25L));
        assertThat(roleCount("DELIVERY_AGENT"), is(8L));
        assertThat(roleCount("RESTAURANT"), is(10L));
        assertThat(count("SELECT count(DISTINCT customer_id) FROM orders"), is(25L));
        assertThat(count("SELECT count(DISTINCT delivery_agent_id) FROM orders WHERE status = 'DELIVERED'"), is(8L));
        assertThat("Some customers have many orders",
                count("SELECT max(n) FROM (SELECT count(*) AS n FROM orders GROUP BY customer_id) c"),
                greaterThan(200L));
        assertThat("Every new restaurant has its manager", count("""
                SELECT count(*) FROM restaurants r
                WHERE NOT EXISTS (SELECT 1 FROM users u WHERE u.restaurant_id = r.id)
                """), is(0L));
        assertThat("Phone numbers are unique", count("SELECT count(DISTINCT phone_number) FROM user_profiles"),
                is(count("SELECT count(*) FROM user_profiles")));
    }

    private void leavesOneDeliveryAgentWithoutDeliveriesThisMonth()
    {
        String deliveriesSince = """
                SELECT count(*) FROM orders o JOIN users u ON u.id = o.delivery_agent_id
                JOIN order_status_changes c ON c.order_id = o.id AND c.status = 'DELIVERED'
                WHERE u.email = 'agent8@mtogo.example' AND c.changed_at >= ?
                """;

        assertThat(count(deliveriesSince, Timestamp.from(MONTH_START)), is(0L));
        assertThat(count(deliveriesSince, Timestamp.from(NOW.minus(Duration.ofDays(365)))), greaterThan(0L));
    }

    private void seedsFeedback()
    {
        double feedbackShare = (double) count("SELECT count(*) FROM order_feedback")
                / count("SELECT count(*) FROM orders WHERE status = 'DELIVERED'");
        assertThat(feedbackShare, is(both(greaterThan(0.35)).and(lessThan(0.45))));
        assertThat("Feedback on orders that are not delivered", count(
                "SELECT count(*) FROM order_feedback f JOIN orders o ON o.id = f.order_id WHERE o.status <> 'DELIVERED'"),
                is(0L));
        double highShare = (double) count("SELECT count(*) FROM order_feedback WHERE overall_rating >= 4")
                / count("SELECT count(*) FROM order_feedback");
        assertThat(highShare, greaterThan(0.6));
    }

    private void marksOldStatusChangesRead()
    {
        Timestamp oneDayAgo = Timestamp.from(NOW.minus(Duration.ofDays(1)));

        assertThat(count("SELECT count(*) FROM order_status_changes WHERE changed_at < ? AND NOT is_read", oneDayAgo),
                is(0L));
        assertThat(count("SELECT count(*) FROM order_status_changes WHERE changed_at >= ? AND is_read", oneDayAgo),
                is(0L));
        assertThat(count("SELECT count(*) FROM order_status_changes WHERE NOT is_read"), greaterThan(0L));
    }

    private long roleCount(String role)
    {
        return count("SELECT count(*) FROM users u JOIN roles r ON r.id = u.role_id WHERE r.name = ?", role);
    }

    private List<Instant> statusTimes(OrderStatus status)
    {
        return jdbc.queryForList("SELECT changed_at FROM order_status_changes WHERE status = ? ORDER BY changed_at",
                Timestamp.class, status.name()).stream().map(Timestamp::toInstant).toList();
    }

    private Map<Long, Map<OrderStatus, Instant>> deliveredOrderTimes()
    {
        Map<Long, Map<OrderStatus, Instant>> times = new HashMap<>();
        jdbc.query("""
                SELECT c.order_id, c.status, c.changed_at FROM order_status_changes c
                JOIN orders o ON o.id = c.order_id WHERE o.status = 'DELIVERED'
                """, row -> {
            times.computeIfAbsent(row.getLong("order_id"), id -> new EnumMap<>(OrderStatus.class))
                    .put(OrderStatus.valueOf(row.getString("status")), row.getTimestamp("changed_at").toInstant());
        });
        return times;
    }

    private static void assertStep(Long orderId, String step, Instant start, Instant end, int minMinutes,
            int maxMinutes)
    {
        Duration duration = Duration.between(start, end);
        assertThat("Order " + orderId + " " + step + " time", duration,
                is(both(greaterThanOrEqualTo(Duration.ofMinutes(minMinutes)))
                        .and(lessThanOrEqualTo(Duration.ofMinutes(maxMinutes)))));
    }

    private static ReplaceSalesTiersDTO.SalesTier tier(String minimumSales, String serviceFee,
            SaveCommissionScaleDTO.Bracket... brackets)
    {
        return new ReplaceSalesTiersDTO.SalesTier(new BigDecimal(minimumSales),
                new SaveCommissionScaleDTO(new BigDecimal(serviceFee), List.of(brackets)));
    }

    private static SaveCommissionScaleDTO.Bracket bracket(String lowerLimit, String ratePercent)
    {
        return new SaveCommissionScaleDTO.Bracket(new BigDecimal(lowerLimit), new BigDecimal(ratePercent));
    }
}

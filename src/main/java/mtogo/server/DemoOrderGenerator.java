package mtogo.server;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.random.RandomGenerator;
import mtogo.feature.address.domain.Address;
import mtogo.feature.address.domain.AddressMapper;
import mtogo.feature.commission.domain.CommissionAmounts;
import mtogo.feature.order.data.DeliveredSale;
import mtogo.feature.order.domain.Order;
import mtogo.feature.order.domain.OrderChannel;
import mtogo.feature.order.domain.OrderFeedback;
import mtogo.feature.order.domain.OrderLine;
import mtogo.feature.order.domain.OrderStatus;
import mtogo.feature.order.domain.OrderStatusChange;
import mtogo.feature.restaurant.domain.MenuItem;
import mtogo.feature.restaurant.domain.Restaurant;
import mtogo.feature.user.domain.User;

/**
 * Generates the demo order history: about 2,500 orders over the 365 days before
 * now, more in recent months, all placed between 10:00 and 23:00 Copenhagen
 * time. Fixed random seeds make the history the same on every run, apart from
 * its times, which follow now, and the orders at either end of the 365 days,
 * which depend on the time of day.
 */
final class DemoOrderGenerator
{
    static final ZoneId COPENHAGEN = ZoneId.of("Europe/Copenhagen");
    private static final long RANDOM_SEED = 104L;
    private static final int DAYS = 365;
    // Placing every order at least this long before now keeps every step of a
    // delivered order in the past. The longest delivery takes 85 minutes, the sum
    // of the longest steps.
    private static final Duration LATEST_PLACEMENT = Duration.ofMinutes(90);
    // The sales that decide a restaurant's sales tier (ADR-009).
    private static final Duration SALES_PERIOD = Duration.ofDays(30);
    private static final Duration READ_AFTER = Duration.ofDays(1);
    private static final double REJECTED_SHARE = 0.05;
    private static final double FEEDBACK_SHARE = 0.4;
    // The steps of an order after it is placed, each with the range of its time in
    // minutes. A rejected order is rejected within the acceptance time.
    private static final List<Step> STEPS = List.of(new Step(OrderStatus.ACCEPTED, 1, 5),
            new Step(OrderStatus.READY, 10, 30), new Step(OrderStatus.PICKED_UP, 2, 15),
            new Step(OrderStatus.DELIVERED, 10, 35));
    // The open orders from the oldest to the newest.
    private static final List<OpenOrder> OPEN_ORDERS = List.of(new OpenOrder(OrderStatus.PICKED_UP, true),
            new OpenOrder(OrderStatus.PICKED_UP, true), new OpenOrder(OrderStatus.PICKED_UP, true),
            new OpenOrder(OrderStatus.READY, true), new OpenOrder(OrderStatus.READY, false),
            new OpenOrder(OrderStatus.READY, false), new OpenOrder(OrderStatus.ACCEPTED, false),
            new OpenOrder(OrderStatus.ACCEPTED, false), new OpenOrder(OrderStatus.PLACED, false),
            new OpenOrder(OrderStatus.PLACED, false));
    private static final List<OrderChannel> CHANNELS = List.of(OrderChannel.WEBSITE, OrderChannel.WEBSITE,
            OrderChannel.WEBSITE, OrderChannel.WEBSITE, OrderChannel.WEBSITE, OrderChannel.APP, OrderChannel.APP,
            OrderChannel.APP, OrderChannel.APP, OrderChannel.TELEPHONE);
    // Mostly 4 to 6.
    private static final List<Integer> RATINGS = List.of(1, 2, 3, 3, 4, 4, 4, 4, 5, 5, 5, 5, 5, 6, 6, 6, 6, 6);

    // The placement times draw from RANDOM_SEED, and each order from its own seed,
    // so leaving out an order at either end of the 365 days doesn't change the
    // others.
    private RandomGenerator random;
    private final Instant now;
    private final List<OrderingRestaurant> restaurants;
    private final List<User> customers;
    private final List<User> deliveryAgents;
    private final User idleDeliveryAgent;
    private final List<DeliveredSale> earlierSales;
    private final AddressMapper addressMapper;
    private final CommissionCalculator commissions;

    /**
     * @param customers
     *            the customers, the first ones ordering the most
     * @param idleDeliveryAgent
     *            one of the delivery agents, who delivers nothing in the current
     *            month
     * @param earlierSales
     *            the deliveries already in the database, which count towards their
     *            restaurant's sales
     */
    DemoOrderGenerator(Instant now, List<OrderingRestaurant> restaurants, List<User> customers,
            List<User> deliveryAgents, User idleDeliveryAgent, List<DeliveredSale> earlierSales,
            AddressMapper addressMapper, CommissionCalculator commissions)
    {
        this.now = now;
        this.restaurants = restaurants;
        this.customers = customers;
        this.deliveryAgents = deliveryAgents;
        this.idleDeliveryAgent = idleDeliveryAgent;
        this.earlierSales = earlierSales;
        this.addressMapper = addressMapper;
        this.commissions = commissions;
    }

    DemoOrders generate()
    {
        List<Placement> placements = placements();
        List<Order> orders = new ArrayList<>();
        List<OrderFeedback> feedback = new ArrayList<>();
        int firstOpenOrder = placements.size() - OPEN_ORDERS.size();
        for (int i = 0; i < placements.size(); i++)
        {
            Instant placedAt = placements.get(i).placedAt();
            random = new SplittableRandom(placements.get(i).randomSeed());
            boolean isOpen = i >= firstOpenOrder;
            Order order = newOrder(placedAt, isOpen);
            if (isOpen)
            {
                OpenOrder openOrder = OPEN_ORDERS.get(i - firstOpenOrder);
                moveThroughSteps(order, placedAt, openOrder.status(), openOrder.isAssigned());
            } else if (random.nextDouble() < REJECTED_SHARE)
            {
                order.moveTo(OrderStatus.REJECTED, placedAt.plus(stepTime(STEPS.getFirst())));
            } else
            {
                moveThroughSteps(order, placedAt, OrderStatus.DELIVERED, true);
                if (random.nextDouble() < FEEDBACK_SHARE)
                {
                    feedback.add(feedbackOn(order));
                }
            }
            markOldStatusChangesRead(order);
            orders.add(order);
        }
        recordCommissions(orders);
        return new DemoOrders(orders, feedback);
    }

    // Two orders a day, one around lunch and one around dinner, keep every 24 hours
    // with an order, even across a change to or from summer time. The extra orders
    // grow towards now. Each placement's random seed follows from its day and its
    // place in that day.
    private List<Placement> placements()
    {
        random = new SplittableRandom(RANDOM_SEED);
        Instant from = now.minus(Duration.ofDays(DAYS));
        Instant until = now.minus(LATEST_PLACEMENT);
        LocalDate firstDay = LocalDate.ofInstant(from, COPENHAGEN);
        List<Placement> placements = new ArrayList<>();
        for (int day = 0; day <= DAYS; day++)
        {
            LocalDate date = firstDay.plusDays(day);
            List<LocalTime> times = new ArrayList<>();
            times.add(timeBetween(LocalTime.of(11, 30), LocalTime.of(13, 30)));
            times.add(timeBetween(LocalTime.of(17, 30), LocalTime.of(20, 0)));
            double growth = (double) day / DAYS;
            double extraOrders = 1.5 + 8 * Math.pow(growth, 1.5);
            int extras = (int) Math.floor(extraOrders + random.nextDouble());
            for (int extra = 0; extra < extras; extra++)
            {
                times.add(extraTime());
            }
            for (int slot = 0; slot < times.size(); slot++)
            {
                Instant placedAt = ZonedDateTime.of(date, times.get(slot), COPENHAGEN).toInstant();
                if (!placedAt.isBefore(from) && !placedAt.isAfter(until))
                {
                    placements.add(new Placement(placedAt, RANDOM_SEED * 1_000_000 + day * 100L + slot));
                }
            }
        }
        placements.sort(Comparator.comparing(Placement::placedAt));
        return placements;
    }

    // Mostly around lunch and dinner, and now and then at any time the
    // restaurants are open.
    private LocalTime extraTime()
    {
        double slot = random.nextDouble();
        if (slot < 0.4)
        {
            return timeBetween(LocalTime.of(11, 0), LocalTime.of(14, 0));
        }
        if (slot < 0.85)
        {
            return timeBetween(LocalTime.of(17, 0), LocalTime.of(21, 30));
        }
        return timeBetween(LocalTime.of(10, 0), LocalTime.of(23, 0));
    }

    // From the start, included, to the end, excluded, to the microsecond, which is
    // what PostgreSQL keeps.
    private LocalTime timeBetween(LocalTime start, LocalTime end)
    {
        long micros = random.nextLong(ChronoUnit.MICROS.between(start, end));
        return start.plus(micros, ChronoUnit.MICROS);
    }

    private Order newOrder(Instant placedAt, boolean isOpen)
    {
        OrderingRestaurant restaurant = pickRestaurant(placedAt, isOpen);
        Order order = new Order();
        order.setCustomer(pickCustomer());
        order.setRestaurant(restaurant.restaurant());
        order.setChannel(CHANNELS.get(random.nextInt(CHANNELS.size())));
        order.setDeliveryAddress(deliveryAddress());
        List<MenuItem> menuItems = new ArrayList<>(restaurant.menuItems());
        Collections.shuffle(menuItems, random);
        int lineCount = 1 + random.nextInt(Math.min(3, menuItems.size()));
        for (MenuItem menuItem : menuItems.subList(0, lineCount))
        {
            order.addLine(OrderLine.of(menuItem, 1 + random.nextInt(3)));
        }
        order.moveTo(OrderStatus.PLACED, placedAt);
        return order;
    }

    // An open order needs a restaurant that accepts orders now.
    private OrderingRestaurant pickRestaurant(Instant placedAt, boolean isOpen)
    {
        List<OrderingRestaurant> candidates = restaurants.stream().filter(restaurant -> restaurant.ordersUntil() == null
                || (!isOpen && placedAt.isBefore(restaurant.ordersUntil()))).toList();
        int totalPopularity = candidates.stream().mapToInt(OrderingRestaurant::popularity).sum();
        int pick = random.nextInt(totalPopularity);
        for (OrderingRestaurant candidate : candidates)
        {
            pick -= candidate.popularity();
            if (pick < 0)
            {
                return candidate;
            }
        }
        throw new IllegalStateException("No restaurant to place a demo order with");
    }

    // The first customers are picked far more often than the last ones, so some
    // customers have many orders.
    private User pickCustomer()
    {
        double weightSum = 0;
        for (int i = 0; i < customers.size(); i++)
        {
            weightSum += customerWeight(i);
        }
        double pick = random.nextDouble() * weightSum;
        for (int i = 0; i < customers.size(); i++)
        {
            pick -= customerWeight(i);
            if (pick < 0)
            {
                return customers.get(i);
            }
        }
        return customers.getLast();
    }

    private static double customerWeight(int index)
    {
        return 1 / Math.pow(index + 1, 0.8);
    }

    private Address deliveryAddress()
    {
        DemoCatalog.PostalArea area = DemoCatalog.POSTAL_AREAS.get(random.nextInt(DemoCatalog.POSTAL_AREAS.size()));
        String street = area.streets().get(random.nextInt(area.streets().size())) + " " + (1 + random.nextInt(150));
        return addressMapper.toDeliveryAddress(street, area.code(), area.city());
    }

    // Moves the order from Placed through each step up to lastStatus, each step
    // taking a time within its range. An assigned order gets its delivery agent
    // when it is ready.
    private void moveThroughSteps(Order order, Instant placedAt, OrderStatus lastStatus, boolean isAssigned)
    {
        List<Step> steps = STEPS.subList(0, STEPS.stream().map(Step::status).toList().indexOf(lastStatus) + 1);
        List<Instant> times = new ArrayList<>();
        Instant at = placedAt;
        for (Step step : steps)
        {
            at = at.plus(stepTime(step));
            times.add(at);
        }
        // An open order's delivery agent is picked as if delivering now.
        Instant deliveredAt = lastStatus == OrderStatus.DELIVERED ? at : now;
        for (int i = 0; i < steps.size(); i++)
        {
            order.moveTo(steps.get(i).status(), times.get(i));
            if (steps.get(i).status() == OrderStatus.READY && isAssigned)
            {
                order.assignDeliveryAgent(pickDeliveryAgent(deliveredAt));
            }
        }
    }

    // The idle delivery agent delivers nothing from the start of the current month.
    private User pickDeliveryAgent(Instant deliveredAt)
    {
        Instant monthStart = YearMonth.from(now.atZone(COPENHAGEN)).atDay(1).atStartOfDay(COPENHAGEN).toInstant();
        List<User> candidates = deliveredAt.isBefore(monthStart)
                ? deliveryAgents
                : deliveryAgents.stream().filter(agent -> agent != idleDeliveryAgent).toList();
        return candidates.get(random.nextInt(candidates.size()));
    }

    // From the step's shortest to its longest time, both included, to the
    // microsecond.
    private Duration stepTime(Step step)
    {
        long minMicros = Duration.ofMinutes(step.minMinutes()).toNanos() / 1_000;
        long maxMicros = Duration.ofMinutes(step.maxMinutes()).toNanos() / 1_000;
        return Duration.of(minMicros + random.nextLong(maxMicros - minMicros + 1), ChronoUnit.MICROS);
    }

    private OrderFeedback feedbackOn(Order order)
    {
        int overallRating = rating();
        String title = switch (overallRating)
        {
            case 1, 2 -> "Ikke tilfreds";
            case 3 -> "Helt okay";
            case 4 -> "God mad";
            default -> "Rigtig god oplevelse";
        };
        return new OrderFeedback(order, random.nextBoolean() ? title : null, null, rating(), overallRating, rating());
    }

    private int rating()
    {
        return RATINGS.get(random.nextInt(RATINGS.size()));
    }

    private void markOldStatusChangesRead(Order order)
    {
        Instant readBefore = now.minus(READ_AFTER);
        order.getStatusChanges().stream().filter(change -> change.getChangedAt().isBefore(readBefore))
                .forEach(OrderStatusChange::markRead);
    }

    // In the order of delivery, so the sales in the 30 days before each delivery
    // are known: the earlier sales and the demo deliveries before it. The order
    // being delivered doesn't count towards them (ADR-009).
    private void recordCommissions(List<Order> orders)
    {
        List<Order> delivered = orders.stream().filter(order -> order.getStatus() == OrderStatus.DELIVERED)
                .sorted(Comparator.comparing(order -> order.getChangedAt(OrderStatus.DELIVERED))).toList();
        Map<Long, Deque<DeliveredSale>> earlierByRestaurant = new HashMap<>();
        earlierSales.stream().sorted(Comparator.comparing(DeliveredSale::deliveredAt))
                .forEach(sale -> earlierByRestaurant.computeIfAbsent(sale.restaurantId(), id -> new ArrayDeque<>())
                        .addLast(sale));
        Map<Long, Deque<DeliveredSale>> salesPeriodByRestaurant = new HashMap<>();
        Map<Long, BigDecimal> salesByRestaurant = new HashMap<>();
        for (Order order : delivered)
        {
            Long restaurantId = order.getRestaurant().getId();
            Instant deliveredAt = order.getChangedAt(OrderStatus.DELIVERED);
            Deque<DeliveredSale> salesPeriod = salesPeriodByRestaurant.computeIfAbsent(restaurantId,
                    id -> new ArrayDeque<>());
            BigDecimal sales = salesByRestaurant.getOrDefault(restaurantId, BigDecimal.ZERO);
            Deque<DeliveredSale> earlier = earlierByRestaurant.getOrDefault(restaurantId, new ArrayDeque<>());
            while (!earlier.isEmpty() && !earlier.peekFirst().deliveredAt().isAfter(deliveredAt))
            {
                DeliveredSale sale = earlier.removeFirst();
                salesPeriod.addLast(sale);
                sales = sales.add(sale.total());
            }
            Instant salesFrom = deliveredAt.minus(SALES_PERIOD);
            while (!salesPeriod.isEmpty() && salesPeriod.peekFirst().deliveredAt().isBefore(salesFrom))
            {
                sales = sales.subtract(salesPeriod.removeFirst().total());
            }
            order.recordCommission(commissions.calculate(restaurantId, sales, order.getTotal()));
            salesPeriod.addLast(new DeliveredSale(restaurantId, deliveredAt, order.getTotal()));
            salesByRestaurant.put(restaurantId, sales.add(order.getTotal()));
        }
    }

    private record Placement(Instant placedAt, long randomSeed)
    {
    }

    private record Step(OrderStatus status, int minMinutes, int maxMinutes)
    {
    }

    // An open order in Ready is assigned to a delivery agent only when isAssigned.
    private record OpenOrder(OrderStatus status, boolean isAssigned)
    {
    }

    /**
     * A restaurant that gets demo orders, with the menu items they are ordered
     * from. A restaurant with {@code ordersUntil} gets orders only before then and
     * no open orders.
     */
    record OrderingRestaurant(Restaurant restaurant, List<MenuItem> menuItems, int popularity, Instant ordersUntil)
    {
    }

    /**
     * The commission feature's calculation of what a restaurant pays for one
     * delivered order.
     */
    @FunctionalInterface
    interface CommissionCalculator
    {
        CommissionAmounts calculate(Long restaurantId, BigDecimal sales, BigDecimal orderTotal);
    }

    record DemoOrders(List<Order> orders, List<OrderFeedback> feedback)
    {
    }
}

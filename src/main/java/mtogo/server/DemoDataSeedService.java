package mtogo.server;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import mtogo.config.AppProperties;
import mtogo.feature.address.domain.AddressMapper;
import mtogo.feature.commission.domain.CommissionService;
import mtogo.feature.commission.presentation.dto.request.ReplaceSalesTiersDTO;
import mtogo.feature.commission.presentation.dto.request.SaveCommissionScaleDTO;
import mtogo.feature.commission.presentation.dto.response.SalesTierDTO;
import mtogo.feature.order.data.OrderBatchRepository;
import mtogo.feature.order.data.OrderRepository;
import mtogo.feature.restaurant.data.MenuItemRepository;
import mtogo.feature.restaurant.data.MenuRepository;
import mtogo.feature.restaurant.data.RestaurantRepository;
import mtogo.feature.restaurant.domain.Menu;
import mtogo.feature.restaurant.domain.MenuItem;
import mtogo.feature.restaurant.domain.Restaurant;
import mtogo.feature.role.domain.RoleName;
import mtogo.feature.user.data.UserRepository;
import mtogo.feature.user.domain.SeededUser;
import mtogo.feature.user.domain.User;
import mtogo.feature.user.domain.UserSeedService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * Seeds demo restaurants, users and a year of orders, so the dashboard and the
 * other views have data to show. Only in the {@code demo} profile, so tests and
 * prod never get it. It seeds once, all together, and never repairs demo data
 * someone has changed.
 */
@Service
@Profile("demo")
public class DemoDataSeedService
{
    private static final Logger LOG = LoggerFactory.getLogger(DemoDataSeedService.class);
    private static final int KEBAB_POPULARITY = 3;
    private static final int BAKERY_POPULARITY = 2;
    // The restaurant whose order history has ended took orders until this long
    // before the demo data was seeded.
    private static final Duration ENDED_FOR = Duration.ofDays(60);
    private static final BigDecimal SALES_TIER_MINIMUM = new BigDecimal("20000.00");
    private static final SaveCommissionScaleDTO SALES_TIER_SCALE = new SaveCommissionScaleDTO(new BigDecimal("4.00"),
            List.of(bracket("0.00", "5.00"), bracket("100.00", "4.00"), bracket("500.00", "3.00"),
                    bracket("1000.00", "2.00")));
    private static final SaveCommissionScaleDTO OWN_SCALE = new SaveCommissionScaleDTO(new BigDecimal("3.00"),
            List.of(bracket("0.00", "5.00"), bracket("300.00", "4.00"), bracket("1000.00", "2.50")));
    // The sales tier of the oldest demo delivery depends on the deliveries in the
    // 30 days before it (ADR-009).
    private static final Duration EARLIER_SALES = Duration.ofDays(365 + 30);

    private final RestaurantRepository restaurants;
    private final MenuRepository menus;
    private final MenuItemRepository menuItems;
    private final UserRepository users;
    private final UserSeedService userSeeds;
    private final CommissionService commissions;
    private final OrderRepository orders;
    private final OrderBatchRepository orderBatches;
    private final AddressMapper addressMapper;
    private final Clock clock;

    public DemoDataSeedService(RestaurantRepository restaurants, MenuRepository menus, MenuItemRepository menuItems,
            UserRepository users, UserSeedService userSeeds, CommissionService commissions, OrderRepository orders,
            OrderBatchRepository orderBatches, AddressMapper addressMapper, Clock clock)
    {
        this.restaurants = restaurants;
        this.menus = menus;
        this.menuItems = menuItems;
        this.users = users;
        this.userSeeds = userSeeds;
        this.commissions = commissions;
        this.orders = orders;
        this.orderBatches = orderBatches;
        this.addressMapper = addressMapper;
        this.clock = clock;
    }

    /**
     * Seeds the demo data, unless a seed password it needs is missing or a demo
     * restaurant already exists. Runs after the seeded users, because their
     * customer and delivery agent are part of the demo data. A seed password that
     * breaks the password rules throws a {@code BadRequestException} and seeds
     * nothing.
     */
    @Transactional
    public void seed(AppProperties.Seed seedPasswords)
    {
        // Not short-circuiting, so the log names every missing password.
        if (isMissing(seedPasswords.customerPassword(), "SEED_CUSTOMER_PASSWORD")
                | isMissing(seedPasswords.deliveryAgentPassword(), "SEED_DELIVERY_AGENT_PASSWORD"))
        {
            return;
        }
        if (restaurants.existsByNameIn(DemoCatalog.restaurantNames()))
        {
            LOG.info("Skipped the demo data, because it is already present");
            return;
        }
        long startedAt = System.nanoTime();
        Instant now = clock.instant();
        List<DemoOrderGenerator.OrderingRestaurant> orderingRestaurants = new ArrayList<>();
        existingRestaurant(DemoCatalog.KEBAB, KEBAB_POPULARITY).ifPresent(orderingRestaurants::add);
        existingRestaurant(DemoCatalog.BAKERY, BAKERY_POPULARITY).ifPresent(orderingRestaurants::add);
        for (DemoCatalog.DemoRestaurant demoRestaurant : DemoCatalog.RESTAURANTS)
        {
            Restaurant restaurant = createRestaurant(demoRestaurant);
            if (demoRestaurant.hasOwnScale())
            {
                commissions.saveRestaurantScale(restaurant.getId(), OWN_SCALE);
            }
            Optional<DemoOrderGenerator.OrderingRestaurant> ordering = switch (demoRestaurant.orderHistory())
            {
                case ONGOING -> ordering(restaurant, demoRestaurant.popularity(), null);
                case ENDED -> ordering(restaurant, demoRestaurant.popularity(), now.minus(ENDED_FOR));
                case NONE -> Optional.empty();
            };
            ordering.ifPresent(orderingRestaurants::add);
        }
        seedUsers(seedPasswords);
        addSalesTier();
        List<User> deliveryAgents = demoUsers(DemoCatalog.AGENT_EMAIL, DemoCatalog.DELIVERY_AGENTS,
                RoleName.DELIVERY_AGENT);
        DemoOrderGenerator.DemoOrders demoOrders = new DemoOrderGenerator(now, orderingRestaurants,
                demoUsers(DemoCatalog.CUSTOMER_EMAIL, DemoCatalog.CUSTOMERS, RoleName.CUSTOMER), deliveryAgents,
                deliveryAgents.getLast(), orders.findDeliveredSalesSince(now.minus(EARLIER_SALES)), addressMapper,
                commissions::calculate).generate();
        orderBatches.insertAll(demoOrders.orders(), demoOrders.feedback());
        LOG.info("Seeded the demo data with {} orders in {} seconds", demoOrders.orders().size(),
                Duration.ofNanos(System.nanoTime() - startedAt).toSeconds());
    }

    private static boolean isMissing(String password, String variable)
    {
        if (StringUtils.hasText(password))
        {
            return false;
        }
        LOG.info("Skipped the demo data, because {} is not set", variable);
        return true;
    }

    private Restaurant createRestaurant(DemoCatalog.DemoRestaurant demoRestaurant)
    {
        Restaurant restaurant = new Restaurant();
        restaurant.setName(demoRestaurant.name());
        restaurant.setAcceptingOrders(demoRestaurant.isAcceptingOrders());
        restaurants.save(restaurant);
        Menu menu = new Menu();
        menu.setName("Menu");
        menu.setDescription("Vores udvalg");
        menu.setActive(true);
        menu.setRestaurant(restaurant);
        menus.save(menu);
        for (int i = 0; i < demoRestaurant.items().size(); i++)
        {
            DemoCatalog.DemoMenuItem demoItem = demoRestaurant.items().get(i);
            MenuItem item = new MenuItem();
            item.setName(demoItem.name());
            item.setDescription(demoItem.description());
            item.setPrice(demoItem.price());
            item.setImageUrl(DemoCatalog.imageUrl(i));
            item.setAvailable(true);
            item.setMenu(menu);
            menuItems.save(item);
        }
        return restaurant;
    }

    // MTOGO Kebab and MTOGO Bakery come from the migrations. Someone may have
    // renamed or removed them on stage, and then they get no demo orders.
    private Optional<DemoOrderGenerator.OrderingRestaurant> existingRestaurant(String name, int popularity)
    {
        return restaurants.findAllByName(name).stream().findFirst()
                .flatMap(restaurant -> ordering(restaurant, popularity, null));
    }

    // A restaurant without an available menu item can't get orders.
    private Optional<DemoOrderGenerator.OrderingRestaurant> ordering(Restaurant restaurant, int popularity,
            Instant ordersUntil)
    {
        List<MenuItem> items = menus.findByRestaurantIdAndIsActiveTrueOrderByIdAsc(restaurant.getId()).stream()
                .flatMap(menu -> menuItems.findByMenuIdAndIsAvailableTrueOrderByIdAsc(menu.getId()).stream()).toList();
        return items.isEmpty()
                ? Optional.empty()
                : Optional.of(new DemoOrderGenerator.OrderingRestaurant(restaurant, items, popularity, ordersUntil));
    }

    private void seedUsers(AppProperties.Seed seedPasswords)
    {
        List<SeededUser> demoUsers = new ArrayList<>(DemoCatalog.CUSTOMERS);
        demoUsers.addAll(DemoCatalog.DELIVERY_AGENTS);
        if (StringUtils.hasText(seedPasswords.restaurantPassword()))
        {
            demoUsers.addAll(DemoCatalog.restaurantManagers());
        } else
        {
            LOG.info("Skipped the demo restaurant managers, because SEED_RESTAURANT_PASSWORD is not set");
        }
        userSeeds.seed(seedPasswords, demoUsers);
    }

    // An admin who has set their own sales tiers keeps them.
    private void addSalesTier()
    {
        List<SalesTierDTO> tiers = commissions.getAll().tiers();
        if (tiers.size() != 1)
        {
            return;
        }
        SalesTierDTO defaultTier = tiers.getFirst();
        SaveCommissionScaleDTO defaultScale = new SaveCommissionScaleDTO(defaultTier.scale().serviceFee(),
                defaultTier.scale().brackets().stream()
                        .map(bracket -> new SaveCommissionScaleDTO.Bracket(bracket.lowerLimit(), bracket.ratePercent()))
                        .toList());
        commissions.replaceTiers(new ReplaceSalesTiersDTO(
                List.of(new ReplaceSalesTiersDTO.SalesTier(defaultTier.minimumSales(), defaultScale),
                        new ReplaceSalesTiersDTO.SalesTier(SALES_TIER_MINIMUM, SALES_TIER_SCALE))));
    }

    // The seeded user of the role comes first, followed by the demo users. A user
    // who already had a demo email with another role takes no part in the orders.
    private List<User> demoUsers(String seededEmail, List<SeededUser> demoUsers, RoleName role)
    {
        List<String> emails = new ArrayList<>(List.of(seededEmail));
        demoUsers.forEach(user -> emails.add(user.email()));
        return emails.stream().flatMap(email -> users.findByEmail(email).stream())
                .filter(user -> user.getRole().getName() == role).toList();
    }

    private static SaveCommissionScaleDTO.Bracket bracket(String lowerLimit, String ratePercent)
    {
        return new SaveCommissionScaleDTO.Bracket(new BigDecimal(lowerLimit), new BigDecimal(ratePercent));
    }
}

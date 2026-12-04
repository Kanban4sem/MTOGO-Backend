package mtogo.feature.order.domain;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import mtogo.feature.address.domain.Address;
import mtogo.feature.address.domain.AddressMapper;
import mtogo.feature.address.domain.AddressService;
import mtogo.feature.address.domain.CheckedAddress;
import mtogo.feature.address.domain.PostalCode;
import mtogo.feature.address.presentation.dto.response.SavedDeliveryAddressDTO;
import mtogo.exceptions.*;
import mtogo.feature.commission.domain.CommissionAmounts;
import mtogo.feature.commission.domain.CommissionService;
import mtogo.feature.order.data.OrderRepository;
import mtogo.feature.order.presentation.dto.request.PlaceOrderDTO;
import mtogo.feature.order.presentation.dto.request.UpdateDeliveryAgentOrderDTO;
import mtogo.feature.order.presentation.dto.request.UpdateRestaurantOrderStatusDTO;
import mtogo.feature.order.presentation.dto.response.AdminOrderSummaryDTO;
import mtogo.feature.order.presentation.dto.response.CustomerOrderDTO;
import mtogo.feature.order.presentation.dto.response.CustomerOrderSummaryDTO;
import mtogo.feature.order.presentation.dto.response.DeliveryAgentOrderDTO;
import mtogo.feature.order.presentation.dto.response.OrderDTO;
import mtogo.feature.order.presentation.dto.response.RestaurantOrderDTO;
import mtogo.feature.restaurant.data.MenuItemRepository;
import mtogo.feature.restaurant.domain.MenuItem;
import mtogo.feature.restaurant.domain.Restaurant;
import mtogo.feature.user.data.UserRepository;
import mtogo.feature.user.domain.CustomerDeliveryAddressService;
import mtogo.feature.user.domain.User;
import mtogo.feature.user.domain.UserProfile;
import mtogo.feature.order.presentation.dto.response.PageDTO;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
public class OrderService
{
    // The sales that decide a restaurant's sales tier.
    private static final Duration SALES_PERIOD = Duration.ofDays(30);

    private final OrderRepository orders;
    private final MenuItemRepository menuItems;
    private final UserRepository users;
    private final OrderMapper mapper;
    private final IPaymentProvider payments;
    private final AddressMapper addresses;
    private final AddressService addressService;
    private final CustomerDeliveryAddressService savedAddresses;
    private final ApplicationEventPublisher events;
    private final CommissionService commissions;
    private final Clock clock;

    public OrderService(OrderRepository orders, MenuItemRepository menuItems, UserRepository users, OrderMapper mapper,
            IPaymentProvider payments, AddressMapper addresses, AddressService addressService,
            CustomerDeliveryAddressService savedAddresses, ApplicationEventPublisher events,
            CommissionService commissions, Clock clock)
    {
        this.orders = orders;
        this.menuItems = menuItems;
        this.users = users;
        this.mapper = mapper;
        this.payments = payments;
        this.addresses = addresses;
        this.addressService = addressService;
        this.savedAddresses = savedAddresses;
        this.events = events;
        this.commissions = commissions;
        this.clock = clock;
    }

    /**
     * Places an order for the customer, charging the order total first. Nothing is
     * saved unless the payment is confirmed. An entered delivery address is checked
     * against the address register before the payment; a saved one is not checked
     * again.
     */
    @Transactional
    public OrderDTO place(Long customerId, PlaceOrderDTO request)
    {
        validateDeliveryAddressChoice(request);
        Map<Long, MenuItem> items = requireMenuItems(request.lines());
        Restaurant restaurant = requireOneRestaurant(items.values());
        items.values().forEach(OrderService::requireOrderable);

        // Reusing an address must see the street and postal area from the same update.
        // An authenticated customer always exists.
        User customer = request.useDefaultAddress() || request.saveAsDefault() || request.deliveryAddressId() != null
                ? users.findByIdForUpdate(customerId).orElseThrow()
                : users.getReferenceById(customerId);
        Address address = deliveryAddress(customer, request);

        Order order = new Order();
        order.setCustomer(customer);
        order.setRestaurant(restaurant);
        order.setDeliveryAddress(address);
        order.setChannel(OrderChannel.WEBSITE);
        request.lines().forEach(line -> order.addLine(OrderLine.of(items.get(line.menuItemId()), line.quantity())));

        if (!payments.charge(order.getTotal(), request.paymentToken()).isConfirmed())
        {
            throw new PaymentRequiredException("The payment was declined");
        }
        if (request.saveAsDefault())
        {
            saveDefaultAddress(customer.getProfile(), address);
        }
        order.moveTo(OrderStatus.PLACED, now());
        Order placed = orders.save(order);
        events.publishEvent(OrderMetrics.OrderStatusChanged.of(placed));
        return mapper.toDTO(placed);
    }

    @Transactional(readOnly = true)
    public List<CustomerOrderSummaryDTO> getCustomerOrders(Long customerId)
    {
        return orders.findAllByCustomerIdOrderByIdDesc(customerId).stream().map(mapper::toCustomerOrderSummaryDTO)
                .toList();
    }

    @Transactional(readOnly = true)
    public PageDTO<CustomerOrderSummaryDTO> getCustomerOrders(Long customerId, int page, int size)
    {
        Page<Order> customerOrders = orders.findAllByCustomerIdOrderByIdDesc(customerId, pageRequest(page, size));
        return PageDTO.of(customerOrders, customerOrders.map(mapper::toCustomerOrderSummaryDTO).getContent());
    }

    @Transactional(readOnly = true)
    public CustomerOrderDTO getCustomerOrder(Long customerId, Long orderId)
    {
        return orders.findByIdAndCustomerId(orderId, customerId).map(mapper::toCustomerOrderDTO)
                .orElseThrow(() -> new NotFoundException("Order not found with id: " + orderId));
    }

    @Transactional(readOnly = true)
    public List<RestaurantOrderDTO> getRestaurantOrders(Long userId)
    {
        List<Order> restaurantOrders = orders.findAllByRestaurantIdOrderByIdDesc(getRestaurantId(userId));
        // The time placed comes from the status changes. They need a query of their
        // own, because Hibernate can't fetch them together with the order lines,
        // and fetching them lazily would cost a query per order.
        if (!restaurantOrders.isEmpty())
        {
            orders.findAllWithStatusChanges(restaurantOrders);
        }
        return restaurantOrders.stream().map(mapper::toRestaurantOrderDTO).toList();
    }

    /**
     * Lists one page of the restaurant's orders, newest first, in the given status
     * or, when it is null, in every status.
     */
    @Transactional(readOnly = true)
    public PageDTO<RestaurantOrderDTO> getRestaurantOrders(Long userId, OrderStatus status, int page, int size)
    {
        Page<Long> ids = orders.findIdsByRestaurantId(getRestaurantId(userId), status, pageRequest(page, size));
        if (!ids.hasContent())
        {
            return PageDTO.of(ids, List.of());
        }
        List<Order> restaurantOrders = orders.findAllWithLinesByIdIn(ids.getContent());
        orders.findAllWithStatusChanges(restaurantOrders);
        return PageDTO.of(ids, restaurantOrders.stream().map(mapper::toRestaurantOrderDTO).toList());
    }

    @Transactional
    public RestaurantOrderDTO updateRestaurantOrderStatus(Long userId, Long orderId,
            UpdateRestaurantOrderStatusDTO request)
    {
        if (!request.status().isSetByRestaurant())
        {
            throw new BadRequestException("A restaurant cannot set an order to " + request.status());
        }
        Order order = orders.findByIdAndRestaurantId(orderId, getRestaurantId(userId))
                .orElseThrow(() -> new NotFoundException("Order not found with id: " + orderId));
        changeStatus(order, request.status());
        return mapper.toRestaurantOrderDTO(order);
    }

    @Transactional(readOnly = true)
    public List<DeliveryAgentOrderDTO> getDeliveryAgentOrders(Long agentId)
    {
        return orders.findAllByDeliveryAgentIdOrStatusAndDeliveryAgentIsNullOrderByIdDesc(agentId, OrderStatus.READY)
                .stream().map(order -> mapper.toDeliveryAgentOrderDTO(order, agentId)).toList();
    }

    @Transactional(readOnly = true)
    public PageDTO<DeliveryAgentOrderDTO> getDeliveryAgentOrders(Long agentId, DeliveryAgentOrderView view, int page,
            int size)
    {
        PageRequest pageRequest = pageRequest(page, size);
        Page<Long> ids = switch (view)
        {
            case UNASSIGNED -> orders.findUnassignedIds(OrderStatus.READY, pageRequest);
            case OPEN -> orders.findIdsByDeliveryAgentId(agentId, List.of(OrderStatus.READY, OrderStatus.PICKED_UP),
                    pageRequest);
            case DELIVERED -> orders.findIdsByDeliveryAgentId(agentId, List.of(OrderStatus.DELIVERED), pageRequest);
        };
        if (!ids.hasContent())
        {
            return PageDTO.of(ids, List.of());
        }
        return PageDTO.of(ids, orders.findAllForDeliveryByIdIn(ids.getContent()).stream()
                .map(order -> mapper.toDeliveryAgentOrderDTO(order, agentId)).toList());
    }

    @Transactional
    public DeliveryAgentOrderDTO updateDeliveryAgentOrder(Long agentId, Long orderId,
            UpdateDeliveryAgentOrderDTO request)
    {
        Order order = orders.findByIdForUpdate(orderId)
                .orElseThrow(() -> new NotFoundException("Order not found with id: " + orderId));
        switch (request.action())
        {
            case TAKE -> order.assignDeliveryAgent(users.getReferenceById(agentId));
            case PICK_UP -> moveDeliveryOrder(order, agentId, OrderStatus.PICKED_UP);
            case DELIVER -> moveDeliveryOrder(order, agentId, OrderStatus.DELIVERED);
        }
        return mapper.toDeliveryAgentOrderDTO(order, agentId);
    }

    private void moveDeliveryOrder(Order order, Long agentId, OrderStatus status)
    {
        if (!order.isAssignedTo(agentId))
        {
            throw new NotFoundException("Order not found with id: " + order.getId());
        }
        changeStatus(order, status);
    }

    private void changeStatus(Order order, OrderStatus status)
    {
        if (status == OrderStatus.DELIVERED)
        {
            deliver(order);
        } else
        {
            order.moveTo(status, now());
        }
        events.publishEvent(OrderMetrics.OrderStatusChanged.of(order));
        UserProfile profile = order.getCustomer().getProfile();
        String phoneNumber = profile.getPhoneNumber();
        if (StringUtils.hasText(phoneNumber))
        {
            String message = "en".equals(profile.getPreferredLanguage())
                    ? "Order %d: %s".formatted(order.getId(), status.getEnglishName())
                    : "Ordre %d: %s".formatted(order.getId(), status.getDanishName());
            events.publishEvent(new OrderStatusSmsSender.OrderStatusSms(phoneNumber, message));
        }
    }

    // The amounts are calculated before the move. The sales query would otherwise
    // flush a delivered order without them, which the database refuses. It also
    // means the order isn't delivered yet, so it can't count towards its own sales.
    // The window ends at the time the move records.
    private void deliver(Order order)
    {
        Instant deliveredAt = now();
        Long restaurantId = order.getRestaurant().getId();
        BigDecimal sales = orders.sumSalesDeliveredBetween(restaurantId, deliveredAt.minus(SALES_PERIOD), deliveredAt);
        CommissionAmounts amounts = commissions.calculate(restaurantId, sales, order.getTotal());
        order.moveTo(OrderStatus.DELIVERED, deliveredAt);
        order.recordCommission(amounts);
    }

    @Transactional(readOnly = true)
    public PageDTO<AdminOrderSummaryDTO> getAdminOrders(Long restaurantId, OrderStatus status, int page, int size)
    {
        Page<Order> adminOrders = orders.findAdminOrders(restaurantId, status, pageRequest(page, size));
        if (adminOrders.hasContent())
        {
            orders.findAllWithStatusChanges(adminOrders.getContent());
        }
        return PageDTO.of(adminOrders, adminOrders.map(mapper::toAdminOrderSummaryDTO).getContent());
    }

    // The API counts pages from 1 and Spring from 0. Each list's query fixes its
    // order, newest first, so the request carries no sort.
    private static PageRequest pageRequest(int page, int size)
    {
        return PageRequest.of(page - 1, size);
    }

    // PostgreSQL keeps microseconds, so a time compared with stored times is cut to
    // that precision.
    private Instant now()
    {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    // Every restaurant manager has a restaurant: the role cannot be assigned
    // without
    // one.
    private Long getRestaurantId(Long userId)
    {
        return users.getReferenceById(userId).getRestaurant().getId();
    }

    private static void validateDeliveryAddressChoice(PlaceOrderDTO request)
    {
        boolean hasNewAddress = request.deliveryAddress() != null;
        int addressChoices = (hasNewAddress ? 1 : 0) + (request.useDefaultAddress() ? 1 : 0)
                + (request.deliveryAddressId() != null ? 1 : 0);
        if (addressChoices != 1)
        {
            throw new BadRequestException("Enter a delivery address or select one saved delivery address");
        }
        if (request.saveAsDefault() && !hasNewAddress)
        {
            throw new BadRequestException("Only an entered delivery address can be saved as the default");
        }
    }

    private Address copyDefaultAddress(User customer)
    {
        Address address = customer.getProfile().getAddress();
        if (address == null || !address.isDefault() || !StringUtils.hasText(address.getStreet()))
        {
            throw new BadRequestException("Your profile has no complete default delivery address");
        }
        PostalCode postalCode = address.getPostalCode();
        return addresses.toDeliveryAddress(address.getStreet(), postalCode.getCode(), postalCode.getCity());
    }

    private static void saveDefaultAddress(UserProfile profile, Address deliveryAddress)
    {
        Address profileAddress = profile.getAddress();
        if (profileAddress == null)
        {
            profileAddress = new Address();
            profileAddress.setPostalCode(new PostalCode());
            profile.setAddress(profileAddress);
        }
        profileAddress.setStreet(deliveryAddress.getStreet());
        PostalCode postalCode = profileAddress.getPostalCode();
        PostalCode deliveryPostalCode = deliveryAddress.getPostalCode();
        postalCode.setCode(deliveryPostalCode.getCode());
        postalCode.setCity(deliveryPostalCode.getCity());
        postalCode.setCountry(deliveryPostalCode.getCountry());
    }

    private Address deliveryAddress(User customer, PlaceOrderDTO request)
    {
        if (request.deliveryAddressId() != null)
        {
            SavedDeliveryAddressDTO saved = savedAddresses.get(customer.getId(), request.deliveryAddressId());
            return addresses.toDeliveryAddress(saved.street(), saved.postalCode(), saved.city());
        }
        if (request.useDefaultAddress())
        {
            return copyDefaultAddress(customer);
        }
        PlaceOrderDTO.DeliveryAddress entered = request.deliveryAddress();
        CheckedAddress checked = addressService.checkDeliveryAddress(PlaceOrderDTO.DELIVERY_ADDRESS_PATHS,
                entered.street(), entered.postalCode(), entered.city());
        return addresses.toDeliveryAddress(checked);
    }

    private Map<Long, MenuItem> requireMenuItems(List<PlaceOrderDTO.OrderLine> lines)
    {
        List<Long> ids = lines.stream().map(PlaceOrderDTO.OrderLine::menuItemId).toList();
        if (new HashSet<>(ids).size() != ids.size())
        {
            throw new BadRequestException("A menu item can appear on only one order line");
        }
        Map<Long, MenuItem> items = menuItems.findAllById(ids).stream()
                .collect(Collectors.toMap(MenuItem::getId, Function.identity()));
        ids.stream().filter(id -> !items.containsKey(id)).findFirst().ifPresent(id -> {
            throw new BadRequestException("Menu item not found with id: " + id);
        });
        return items;
    }

    private static Restaurant requireOneRestaurant(Collection<MenuItem> items)
    {
        Map<Long, Restaurant> restaurants = items.stream().map(MenuItem::getRestaurant)
                .collect(Collectors.toMap(Restaurant::getId, Function.identity(), (first, same) -> first));
        if (restaurants.size() > 1)
        {
            throw new BadRequestException("An order can only contain menu items from one restaurant");
        }
        return restaurants.values().iterator().next();
    }

    private static void requireOrderable(MenuItem item)
    {
        if (!item.getRestaurant().canAcceptOrders())
        {
            throw new ConflictException("The restaurant does not accept orders");
        }
        if (!item.isOnActiveMenu())
        {
            throw new ConflictException("Menu item is not on an active menu: " + item.getName());
        }
        if (!item.isAvailable())
        {
            throw new ConflictException("Menu item is not available: " + item.getName());
        }
    }
}

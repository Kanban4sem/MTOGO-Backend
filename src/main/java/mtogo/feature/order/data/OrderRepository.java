package mtogo.feature.order.data;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import mtogo.feature.order.domain.Order;
import mtogo.feature.order.domain.OrderStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrderRepository extends JpaRepository<Order, Long>
{
    @EntityGraph(attributePaths = {"deliveryAddress", "deliveryAddress.postalCode"})
    List<Order> findAllByCustomerIdOrderByIdDesc(Long customerId);

    Optional<Order> findByIdAndCustomerId(Long id, Long customerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from Order o where o.id = :id and o.customer.id = :customerId")
    Optional<Order> findCustomerOrderForUpdate(@Param("id") Long id, @Param("customerId") Long customerId);

    @EntityGraph(attributePaths = "lines")
    List<Order> findAllByRestaurantIdOrderByIdDesc(Long restaurantId);

    /**
     * Fetches the status changes of orders already loaded in this transaction.
     * Hibernate fills them into the same entities, because it can't fetch the
     * status changes in the query that fetches the order lines.
     */
    @EntityGraph(attributePaths = "statusChanges")
    @Query("select o from Order o where o in :orders")
    List<Order> findAllWithStatusChanges(@Param("orders") Collection<Order> orders);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Order> findByIdAndRestaurantId(Long id, Long restaurantId);

    @EntityGraph(attributePaths = {"restaurant", "deliveryAddress", "deliveryAddress.postalCode", "lines"})
    List<Order> findAllByDeliveryAgentIdOrStatusAndDeliveryAgentIsNullOrderByIdDesc(Long deliveryAgentId,
            OrderStatus status);

    long countByStatusAndDeliveryAgentIsNull(OrderStatus status);

    @EntityGraph(attributePaths = "restaurant")
    @Query(value = """
            select o from Order o
            where (:restaurantId is null or o.restaurant.id = :restaurantId)
              and (:status is null or o.status = :status)
            order by o.id desc
            """, countQuery = """
            select count(o) from Order o
            where (:restaurantId is null or o.restaurant.id = :restaurantId)
              and (:status is null or o.status = :status)
            """)
    Page<Order> findAdminOrders(@Param("restaurantId") Long restaurantId, @Param("status") OrderStatus status,
            Pageable pageable);

    @EntityGraph(attributePaths = {"deliveryAddress", "deliveryAddress.postalCode"})
    Page<Order> findAllByCustomerIdOrderByIdDesc(Long customerId, Pageable pageable);

    /**
     * Finds one page of ids of the restaurant's orders, newest first, in the given
     * status or, when it is null, in every status. The orders come from
     * {@link #findAllWithLinesByIdIn}, because a query that fetches the order lines
     * can't be paged in SQL.
     */
    @Query(value = """
            select o.id from Order o
            where o.restaurant.id = :restaurantId and (:status is null or o.status = :status)
            order by o.id desc
            """, countQuery = """
            select count(o) from Order o
            where o.restaurant.id = :restaurantId and (:status is null or o.status = :status)
            """)
    Page<Long> findIdsByRestaurantId(@Param("restaurantId") Long restaurantId, @Param("status") OrderStatus status,
            Pageable pageable);

    @EntityGraph(attributePaths = "lines")
    @Query("select o from Order o where o.id in :ids order by o.id desc")
    List<Order> findAllWithLinesByIdIn(@Param("ids") Collection<Long> ids);

    /**
     * Finds one page of ids of the orders in the given status that no delivery
     * agent has taken, newest first.
     */
    @Query(value = """
            select o.id from Order o
            where o.status = :status and o.deliveryAgent is null
            order by o.id desc
            """, countQuery = """
            select count(o) from Order o
            where o.status = :status and o.deliveryAgent is null
            """)
    Page<Long> findUnassignedIds(@Param("status") OrderStatus status, Pageable pageable);

    /**
     * Finds one page of ids of the delivery agent's orders in one of the given
     * statuses, newest first.
     */
    @Query(value = """
            select o.id from Order o
            where o.deliveryAgent.id = :agentId and o.status in :statuses
            order by o.id desc
            """, countQuery = """
            select count(o) from Order o
            where o.deliveryAgent.id = :agentId and o.status in :statuses
            """)
    Page<Long> findIdsByDeliveryAgentId(@Param("agentId") Long agentId,
            @Param("statuses") Collection<OrderStatus> statuses, Pageable pageable);

    @EntityGraph(attributePaths = {"restaurant", "deliveryAddress", "deliveryAddress.postalCode", "lines"})
    @Query("select o from Order o where o.id in :ids order by o.id desc")
    List<Order> findAllForDeliveryByIdIn(@Param("ids") Collection<Long> ids);

    @Query("""
            select new mtogo.feature.order.data.BonusDelivery(o.total, o.commission, c.changedAt, f.deliveryRating)
            from Order o
            join o.statusChanges c
            left join OrderFeedback f on f.order = o
            where o.deliveryAgent.id = :agentId
              and o.status = mtogo.feature.order.domain.OrderStatus.DELIVERED
              and c.status = mtogo.feature.order.domain.OrderStatus.DELIVERED
              and c.changedAt >= :from and c.changedAt < :until
            """)
    List<BonusDelivery> findBonusDeliveries(@Param("agentId") Long agentId, @Param("from") Instant from,
            @Param("until") Instant until);

    /**
     * Finds the sales of the orders delivered from {@code from}, included, at every
     * restaurant.
     */
    @Query("""
            select new mtogo.feature.order.data.DeliveredSale(o.restaurant.id, c.changedAt, o.total)
            from Order o
            join o.statusChanges c
            where o.status = mtogo.feature.order.domain.OrderStatus.DELIVERED
              and c.status = mtogo.feature.order.domain.OrderStatus.DELIVERED
              and c.changedAt >= :from
            """)
    List<DeliveredSale> findDeliveredSalesSince(@Param("from") Instant from);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from Order o where o.id = :id")
    Optional<Order> findByIdForUpdate(@Param("id") Long id);

    /**
     * Finds the orders in one of the given statuses, and the orders with a status
     * change between {@code from} and {@code until}, both included, with their
     * status changes.
     */
    @EntityGraph(attributePaths = "statusChanges")
    @Query("""
            select o from Order o
            where o.status in :statuses
               or exists (select c from OrderStatusChange c
                          where c.order = o and c.changedAt between :from and :until)
            """)
    List<Order> findAllByStatusInOrChangedBetween(@Param("statuses") Collection<OrderStatus> statuses,
            @Param("from") Instant from, @Param("until") Instant until);

    /**
     * Sums the totals of the restaurant's delivered orders whose move to Delivered
     * lies between {@code from} and {@code until}, both included.
     */
    @Query("""
            select coalesce(sum(o.total), 0) from Order o
            where o.restaurant.id = :restaurantId
              and o.status = mtogo.feature.order.domain.OrderStatus.DELIVERED
              and exists (select c from OrderStatusChange c
                          where c.order = o and c.status = mtogo.feature.order.domain.OrderStatus.DELIVERED
                            and c.changedAt between :from and :until)
            """)
    BigDecimal sumSalesDeliveredBetween(@Param("restaurantId") Long restaurantId, @Param("from") Instant from,
            @Param("until") Instant until);
}

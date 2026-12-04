# Load the order lists without a query per order

**Version:** 1.0 · **Date:** 2026-12-03 · **Issue:** #106 · **Feature flag:** None

## Acceptance criteria

Copied from #106. The issue is the source: change the issue first, then this copy.

- [ ] Listing a restaurant's, a customer's or a delivery agent's orders runs the same number of SQL statements for 1 order as for 20, shown by a test
- [ ] The three list endpoints answer as before

## Behaviour

1. A restaurant manager's list of the restaurant's orders runs the same number of SQL statements however many orders it holds.
2. A customer's list of their orders runs the same number of SQL statements however many orders it holds.
3. A delivery agent's list of their own orders and the Ready orders without a delivery agent runs the same number of SQL statements however many orders it holds.
4. Each list shows every order once, newest first, as before.
5. The restaurant manager's list shows each order's time placed and its order lines in the order they were added, as before.
6. The customer's list shows each order's delivery address with its street, postal code, city and country, as before.
7. The delivery agent's list shows each order's restaurant name, delivery address and order lines, as before.
8. The paths, response bodies and status codes of the three list endpoints don't change.

## Implementation decisions

- **Fetching:** each of the three list queries in the order repository loads, in the same query, the associations its mapper reads:
  - **The restaurant's orders:** the order lines. The mapper also reads the time placed from the status changes, which a second query fetches for the orders the first one loaded, so the list costs 2 queries however many orders it holds. An empty list skips the second query.
  - **The customer's orders:** the delivery address and its postal code. The restaurant is no longer fetched, because the customer summary reads only the restaurant's id, which comes from the order's own foreign key.
  - **The delivery agent's orders:** the restaurant, the delivery address, its postal code and the order lines.
- **Mechanism:** an `@EntityGraph` on each repository method, as the customer's and delivery agent's lists already use. Values that come from a Hibernate proxy's id, such as the menu item's id on an order line, the restaurant's id and the assigned delivery agent's id, need no fetch.
- **Rejected: `hibernate.default_batch_fetch_size`.** Batch fetching still adds a query for each batch once a list grows past the batch size, so it can't meet "the same number of statements however many orders".
- **Rejected: `@Fetch(FetchMode.SUBSELECT)` on the order lines.** It changes how order lines load for every query on orders, including the management dashboard's, not just the three lists.
- **One collection per query:** only the order lines are fetched with an order, because Hibernate refuses to fetch two lists at once. The customer's and delivery agent's mappers don't read status changes, so they stay lazy there. The restaurant's mapper reads them for the time placed, so a second repository method fetches the status changes of the orders already loaded (`where o in :orders`), and Hibernate fills them into the same entities.
- **Rejected for status changes: `@Fetch(FetchMode.SUBSELECT)` or a `Set`.** `SUBSELECT` fetching changes how status changes load for every query on orders. A `Set` changes the entity's API and multiplies the rows by order lines times status changes.
- **Duplicate rows:** joining the order lines returns one row per order line. Hibernate 7 removes duplicate root orders, so a list still holds each order once. The test in Testing decisions proves it.
- **Sorting:** the lists stay sorted newest first by id, and the order lines stay sorted by id.
- **Connections:** `spring.jpa.open-in-view` stays `false`, so a list request gives its database connection back when the service's read-only transaction ends.
- **API contract:** no change to paths, DTOs or status codes. No frontend issue.
- **Schema:** no migration.
- **Feature flag:** none. The responses don't change, only the number of queries behind them.

## Testing decisions

- **Service, statement count** (`OrderServiceTest`, `@SpringBootTest`, `@SharedDatabase`): one parameterized test reading `/testcases/order/order-service/get-orders-statement-count.csv`.
  - **Rows:** one row per list: `RESTAURANT`, `CUSTOMER` and `DELIVERY_AGENT`.
  - **Technique:** EP on the number of orders: one order, and many orders (20).
  - **Data:** each order has 2 order lines. The customer's and delivery agent's orders are spread over two restaurants, so a restaurant loaded per order would show in the count. The restaurant's list holds only its own orders.
  - **Check:** the test lists 1 order, then 20, and asserts that both runs prepare the same number of SQL statements.
- **Same test, the 20-order list's contents:** it asserts that the list holds 20 orders, each once and newest first, plus the fields each list's mapper reads, so the test shows the fetched associations come back unchanged:
  - **`CUSTOMER`:** each order's delivery address, with street, postal code, city and country.
  - **`DELIVERY_AGENT`:** each order's restaurant name, its delivery address with street, postal code, city and country, and its 2 order lines in order.
  - **`RESTAURANT`:** each order's time placed and its 2 order lines in order.
- **Counting statements:** Hibernate statistics are on in the test properties only (`spring.jpa.properties.hibernate.generate_statistics=true`). The per-session statistics log line is silenced there. A helper in `mtogo.testsupport` resets the statistics and reads the prepared-statement count from the `EntityManagerFactory`.
- **Access, unchanged:** the `get-all-access` CSVs of `RestaurantOrderControllerTest`, `CustomerOrderControllerTest` and `DeliveryAgentOrderControllerTest` stay as the access decision tables. They answer `401`, `403`, or `200` with an empty list, so they don't cover the response content. The service test above covers that.
- **Prior art:** `getDeliveryAgentOrdersShowsAvailableAndOwnOrders` in `OrderServiceTest` with `get-delivery-agent-orders-visibility.csv`, and `OrderTestData` for building orders.

## Out of scope

- Limiting the length of the order lists: #107.
- Re-running #79's load test. It belongs to #107's follow-up, so one run measures both changes.
- Other lists and single-order reads. The customer's order notifications run no query per notification, and a single order's lazy loads don't grow with the number of orders.

## Further notes

Found by #79's result in [docs/load-testing.md](../load-testing.md).

**For #107:** Hibernate can't put a SQL limit on a query that join-fetches a collection. It pages in memory and logs HHH90003004. So `Pageable` can't simply be added to the restaurant's and the delivery agent's list queries. One way that works is to select one page of order ids first, then fetch those orders with their order lines. This note is posted on #107.

## Implementation notes

<!-- Written by /mtogo-implement and /mtogo-review. -->

### Spec 1.0 - 2026-12-03 - #106

- **Built:** The customer's list fetches each order's delivery address and postal code in its query, and no longer fetches the restaurant. The delivery agent's list also fetches the order lines. The restaurant's list fetches the order lines, and `OrderService.getRestaurantOrders` then runs `OrderRepository.findAllWithStatusChanges`, which fetches the status changes of the loaded orders for the time placed. Before the change, the list of 20 orders ran 38 more statements than the list of 1 for the restaurant and the customer, and 19 more for the delivery agent. Now it runs none.
- **Deviations:** None from the spec as agreed in this session. The first draft said status changes stay lazy in all three lists. The restaurant's mapper reads them for the time placed, so the developer chose the second query, and the spec was edited before it reached `main`.
- **Tests:** `OrderServiceTest.getOrdersRunsTheSameStatementsHoweverManyOrders` with `get-orders-statement-count.csv` counts the statements with `mtogo.testsupport.StatementCountUtil`, asserts that the lists of 1 and 20 orders run the same number, and checks the 20-order list's contents. The customer's and delivery agent's orders are spread over two restaurants. Without the restaurant fetch, the delivery agent's list of 20 runs one more statement than its list of 1, and the test fails. Statistics are on in `src/test/resources/config/application.properties`. `./mvnw verify` passes with an English JVM locale. On a host with a Danish locale, `GlobalExceptionHandlerTest.validationErrors` fails before and after this change, because Bean Validation messages come back in Danish.
- **Follow-up:** None. The note for #107 under Further notes is posted on #107, including that `findAllWithStatusChanges` must get the same page of orders the first query loaded.

## Changelog

| Version | Date       | Change        | Issue |
| ------- | ---------- | ------------- | ----- |
| 1.0     | 2026-12-03 | First version | #106  |

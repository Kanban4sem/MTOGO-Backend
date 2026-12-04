# Limit the length of the order lists

**Version:** 1.0 · **Date:** 2026-12-04 · **Issue:** #107 · **Feature flag:** None

## Acceptance criteria

Copied from #107. The issue is the source: change the issue first, then this copy.

- [ ] A paged request to each of the three lists answers with at most the requested size, and never more than 50 orders, however many orders the account has, shown by a test
- [ ] Every order the frontend shows today can be reached through the paged lists: the restaurant's by status, the delivery agent's by view, shown by a test
- [ ] Requests without `page` answer as before, so the current frontend keeps working

## Behaviour

1. A customer can list one page of their orders, newest first.
2. A restaurant manager can list one page of their restaurant's orders, newest first, in every order status or in one chosen order status.
3. A restaurant manager's page never holds another restaurant's orders.
4. A delivery agent can list one page of one view, newest first:
   - **Unassigned:** the unassigned orders, at any restaurant.
   - **Open:** their own orders in Ready or PickedUp.
   - **Delivered:** their own orders in Delivered.
5. A delivery agent's page never holds an order assigned to another delivery agent.
6. A page holds at most the requested number of orders. The default is 10, and the most a page can hold is 50.
7. Every page reports its page number, its size, the total number of orders in the list and the number of pages.
8. Paging through a list from page 1 to the last page shows each of its orders exactly once, as long as no order is added or changes status meanwhile.
9. A page past the last one holds no orders and reports the real totals.
10. A page shows the same fields for each order as the unpaged list: the restaurant manager's has the time placed and the order lines in the order they were added; the customer's has the delivery address; the delivery agent's has the restaurant name, the delivery address and the order lines.
11. The number of SQL statements that listing a page runs doesn't grow with the number of orders. The count of the whole list runs only when the page is full or isn't page 1, since a page 1 that isn't full already holds the whole list.
12. The lists refuse a page number below 1, a size below 1 or above 50, an unknown order status or view, and a delivery agent's page request without a view.
13. During the transition, a list request without a page number answers with every order, as before, and ignores any size, order status or view it carries.
14. Only a customer, restaurant manager or delivery agent can list their own kind of orders, paged or not.

## Implementation decisions

- **ADR:** [ADR-013 Paging list endpoints](../adr/013-paging-list-endpoints.md), `Accepted`, sets the paging convention this spec follows.
- **API contract**, for `GET /v1/customer/orders`, `GET /v1/restaurant/orders` and `GET /v1/delivery-agent/orders`:
  - A request with `page` goes to a new paged handler. A request without `page` goes to the existing handler, unchanged, which still answers with the full JSON array and ignores `size`, `status` and `view`. Spring tells them apart by the mapping's `params` condition (`page` and `!page`). springdoc merges two handlers on one path into one operation, so the existing handler is hidden from the OpenAPI document with `@Hidden`, and the paged operation's description says that a request without `page` still answers the full list.
  - **`page`:** 1-based, at least 1.
  - **`size`:** default 10, from 1 to 50. The same `@RequestParam` with `@Min` and `@Max` as the admin dashboard's `days`.
  - **`status`:** restaurant only, optional, one order status. Without it, every status is listed.
  - **`view`:** delivery agent only, required on a paged request: `UNASSIGNED`, `OPEN` or `DELIVERED`.
  - **Status codes:** `200` with the page. `400` for a `page` or `size` out of range, an unknown `status` or `view`, or a missing `view`. `401` without a token, and `403` with a token for another role.
  - **Response:** `PageDTO<T>` with `items`, `page`, `size`, `totalItems` and `totalPages`. The items are the existing `CustomerOrderSummaryDTO`, `RestaurantOrderDTO` and `DeliveryAgentOrderDTO`.
- **`PageDTO`:** a generic record in `mtogo.feature.order.presentation.dto.response`, because only the order feature pages so far. It moves to shared code when a second feature pages, as coding standards rule 12 and ADR-013 say. One factory method builds it from Spring's `Page` and the mapped items and converts the 0-based page number to 1-based. Spring's `Page` is never serialized.
- **Service:** `OrderService` gets a paged method for each list that returns `PageDTO`. It builds `PageRequest.of(page - 1, size)` without a `Sort`, because each query fixes newest first by id. The unpaged methods stay as they are.
- **Delivery agent's view:** a domain enum, `DeliveryAgentOrderView`, with `UNASSIGNED`, `OPEN` and `DELIVERED`. The names follow the glossary: **unassigned order**, and **open order** for the agent's own orders that aren't final. An assigned order can only be Ready, PickedUp or Delivered, so the three views together cover every order the unpaged list shows. The frontend's tab labels are UI copy and stay as they are.
- **Queries**, in `OrderRepository`:
  - **Customer:** one paged query of orders with today's entity graph (the delivery address and its postal code), plus its count. At most 2 statements.
  - **Delivery agent:** one id query for the view, `select o.id … order by o.id desc` with an explicit count query, returning a `Page` of ids. `UNASSIGNED` has its own id query, and `OPEN` and `DELIVERED` share one that takes a list of statuses. Then one query loads those orders by id, newest first, with the restaurant, the delivery address, its postal code and the order lines. At most 3 statements. The view predicates:
    - `UNASSIGNED`: status Ready and no delivery agent.
    - `OPEN`: assigned to the agent, in Ready or PickedUp.
    - `DELIVERED`: assigned to the agent, in Delivered.
  - **Restaurant:** one id query with `(:status is null or o.status = :status)` and a matching count. Then the orders by id with their order lines, newest first. Then the existing `findAllWithStatusChanges` on exactly those orders, for the time placed. At most 4 statements.
  - **The count query** runs only when the page is full or isn't page 1. Spring Data skips it otherwise, because the page already holds the whole list.
  - **An empty page** skips the queries that load orders by id and their status changes.
  - Rejected: `Pageable` on the queries that fetch order lines. Hibernate would load every row and page in memory (HHH90003004).
- **Guard:** `spring.jpa.properties.hibernate.query.fail_on_pagination_over_collection_fetch=true` in `application.properties`. A query that pages over a collection fetch then fails instead of paging in memory. No query does that today, and the full suite must pass with it on.
- **Indexes:** none added. The existing indexes on `customer_id` and `restaurant_id`, the partial index on `delivery_agent_id` and the index for unassigned Ready orders are enough at our scale.
- **Access:** each paged handler carries its own `@PreAuthorize`, the same role as the existing handler on its path. `SecurityConfig` and `CorsConfig` don't change, because the paths don't.
- **Schema:** no migration.
- **Rollout:** expand and contract. This issue adds the paged handlers. Kanban4sem/MTOGO-Frontend#82 moves the frontend to them. #113 removes the unpaged handlers and defaults `page` to 1.
- **Feature flag:** none. The change is opt-in by `page`, and the unpaged responses don't change, so no user sees a difference until the frontend changes.

## Testing decisions

Service tests live in `OrderServiceTest` (`@SpringBootTest`, `@SharedDatabase`), with their CSVs in `/testcases/order/order-service/`. Controller tests use RestAssured against the real port (`given().port(serverPort)`), as in `CustomerOrderControllerTest`. Their CSVs go in each controller's folder under `/testcases/order/`.

1. **Page window** (`get-order-pages`, EP on the page's position). Each list holds 12 orders. Rows per list: `CUSTOMER`, `RESTAURANT` without a status, and `DELIVERY_AGENT` with `DELIVERED`.
   - Page 1 at size 10 holds 10 orders, page 2 holds the last 2, and page 3 holds none.
   - Every row checks `totalItems` 12, `totalPages` 2 and newest first. Pages 1 and 2 together hold each order exactly once.
2. **Maximum** (rows in `get-order-pages`, BVA at the cap, acceptance criterion 1). For each list, the account has 51 orders. Size 50 gives 50 orders with `totalItems` 51 and `totalPages` 2.
3. **Restaurant by status** (`get-restaurant-orders-by-status`, EP over the six statuses plus null, acceptance criterion 2).
   - The restaurant has one order in each status, and another restaurant has a Placed order.
   - Each status gives exactly that order. No status gives all six and nothing from the other restaurant.
   - The null row also catches Postgres failing to infer the type of a null parameter.
4. **Delivery agent by view** (`get-delivery-agent-orders-by-view`, decision table, acceptance criterion 2).
   - Conditions: assigned to the agent, to another agent or to no one, by Ready, PickedUp or Delivered.
   - Each view gives exactly its rule's orders. No view gives another agent's orders.
   - Prior art: `getDeliveryAgentOrdersShowsAvailableAndOwnOrders` with `get-delivery-agent-orders-visibility`.
5. **Statement count** (`get-order-pages-statement-count`, EP: 1 order and 20).
   - Rows: `CUSTOMER`, `RESTAURANT` and `DELIVERY_AGENT` with `DELIVERED`.
   - At size 50, a page of 1 order and a page of 20 run the same number of statements.
   - The 20-order page holds the fields each mapper reads, as in #106.
   - Prior art: `getOrdersRunsTheSameStatementsHoweverManyOrders` with `mtogo.testsupport.StatementCountUtil`.
6. **Paging parameters** (`get-all-paging-params` per controller: BVA and EP).
   - `page` 0 → `400`, and 1 and 2 → `200`.
   - `size` 0 → `400`, 1, 2, 49 and 50 → `200`, and 51 → `400`.
   - An unknown `status` (restaurant) or `view` (delivery agent) → `400`.
   - A paged delivery agent request without `view` → `400`.
7. **Transition** (`get-all-transition` per controller: EP on the parameters, acceptance criterion 3).
   - No parameters → a JSON array.
   - `size`, `status` or `view` without `page` → a JSON array with every order, so the parameter is ignored.
   - `page=1` → an object with `items`, `page`, `size`, `totalItems` and `totalPages`.
8. **Access** (the existing `get-all-access` CSVs with paged rows added: decision table on token and role). No token → `401`, another role → `403`, the list's own role → `200`. This catches a paged handler without its own `@PreAuthorize`.
9. **API contract** (`@Test` per controller). Each list's documented `GET` operation is the paged one, with `page` and `size`, so the hidden handler doesn't leak into it. Its `200` response is a `PageDTO`, and its `400` is a `ValidationProblemDTO`.

## Out of scope

- **Removing the unpaged handlers and defaulting `page` to 1:** #113, blocked by Kanban4sem/MTOGO-Frontend#82.
- **Re-running #79's load test:** #113, so one run measures the paged lists without the unpaged path.
- **Moving the frontend to the paged lists:** Kanban4sem/MTOGO-Frontend#82, blocked by #107. That includes showing all six statuses in the restaurant's filter and removing an order from its view after a delivery action.
- **Counts per status in the restaurant's response:** noted as a possible follow-up only. No issue.
- **"Open orders" as one option in the restaurant's filter:** a new feature, not part of limiting the lists.
- **Changing a list's sort order:** each list stays newest first.
- **New indexes and keyset paging:** see ADR-013.

## Further notes

- During the transition, a request with `size`, `status` or `view` but without `page` still answers with the old full list.
- Pages are counted when they're requested. An order added or changing status between two requests can move between pages or views, so it can appear twice or be skipped while paging.

## Implementation notes

<!-- Written by /mtogo-implement and /mtogo-review. -->

### Spec 1.0 - 2026-12-04 - #107

- **Built:** `GET /v1/customer/orders`, `/v1/restaurant/orders` and `/v1/delivery-agent/orders` answer one page with `page`, an optional `size` from 1 to 50 (10 by default), the restaurant's optional `status` and the delivery agent's required `view`. A page is a `PageDTO` in `mtogo.feature.order.presentation.dto.response`, built by `PageDTO.of` from Spring's `Page`. `OrderService` has a paged overload of each list. The customer's page uses `findAllByCustomerIdOrderByIdDesc` with a `Pageable`. The restaurant's page takes ids from `findIdsByRestaurantId`, then loads the orders with `findAllWithLinesByIdIn` and their status changes with `findAllWithStatusChanges`. The delivery agent's page takes ids from `findUnassignedIds` or `findIdsByDeliveryAgentId`, then loads the orders with `findAllForDeliveryByIdIn`. The view is the domain enum `DeliveryAgentOrderView`. An empty page skips loading orders. `hibernate.query.fail_on_pagination_over_collection_fetch` is on in `application.properties`. Requests without `page` reach the unchanged handlers. The paged handlers declare no `@ApiResponse`, so the OpenAPI document keeps their `200` with `PageDTO`, and `ValidationProblemConfig` documents their `400`.
- **Deviations:** The spec was edited in place, since it isn't on `main` yet. The unpaged handlers carry `@Hidden` instead of a deprecated summary, because springdoc merged both handlers on a path into one operation that had the old summary and the paged parameters. The developer chose this. The statement count test compares a page of 1 with a page of 20 at size 50, so both skip the count query, and no test measures a page that runs it.
- **Tests:** `OrderServiceTest` with `get-order-pages.csv`, which holds the page window and the 50-order rows, `get-restaurant-orders-by-status.csv`, `get-delivery-agent-orders-by-view.csv` and `get-order-pages-statement-count.csv` in `order-service`. `ListedOrders.add(count, status)` adds orders in one status, and the window tests compare each page with its slice of the full list, field by field. `CustomerOrderControllerTest`, `RestaurantOrderControllerTest` and `DeliveryAgentOrderControllerTest` with `get-all-paging-params.csv`, `get-all-transition.csv` and paged rows in `get-all-access.csv`, plus `getAllContract`, which checks that the documented operation is the paged one, with a `PageDTO` `200` and a `ValidationProblemDTO` `400`. `./mvnw verify` passes (1266 tests) on `main` with #114.
- **Follow-up:** #115: endpoints that declare an `@ApiResponse` lose their documented `200` in the OpenAPI document, such as `/v1/admin/dashboard`. The three paged lists no longer declare one.

## Changelog

| Version | Date       | Change        | Issue |
| ------- | ---------- | ------------- | ----- |
| 1.0     | 2026-12-04 | First version | #107  |

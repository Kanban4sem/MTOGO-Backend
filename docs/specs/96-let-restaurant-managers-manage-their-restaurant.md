# Let restaurant managers manage their restaurant

**Version:** 2.0 · **Date:** 2026-12-04 · **Issue:** #96 · **Feature flag:** None

## Acceptance criteria

Copied from [issue #96](https://github.com/Kanban4sem/MTOGO-Backend/issues/96).

- [ ] A restaurant manager can edit their own restaurant's details and set whether it accepts orders
- [ ] A restaurant manager can deactivate their restaurant, and reactivate it if they deactivated it themselves
- [ ] A restaurant manager can't change another restaurant
- [ ] Customers don't see a deactivated restaurant

## Behaviour

1. A restaurant manager can read their restaurant's profile in every activation state.
2. A restaurant manager can change their restaurant's name. The name is required, must contain non-whitespace text and can have at most 100 characters. The API trims surrounding whitespace before saving.
3. A restaurant manager can turn order acceptance on or off. The saved setting takes effect whenever the restaurant is active.
4. A restaurant manager can deactivate their restaurant and reverse a self-deactivation. Sending the current setting again succeeds. If an admin deactivated the restaurant, a manager's request to activate it returns `409` and a request to deactivate it preserves the admin's decision.
5. Visitors can list the restaurant and read its menus when it is active and accepts orders. Otherwise the list omits the restaurant and direct menu requests return `404`.
6. Customers who still have a menu item in their basket receive `409` when they try to order from a deactivated restaurant. Orders already placed can continue through their lifecycle.
7. Admin dashboard rows keep showing every restaurant and report whether it currently accepts orders.
8. A manager can read their restaurant's reasons for the current admin deactivation in the profile, as described in [issue #97](97-let-admins-deactivate-restaurants-and-contact-their-managers.md).

## Implementation decisions

- Every route uses the restaurant association of the authenticated user. All routes require the `RESTAURANT` role. Requests carry no target restaurant ID.
- The four routes return `200` with `{ id, name, acceptsOrders, activation, deactivationReasons }`. The profile's `acceptsOrders` is the saved setting. `activation` is `ACTIVE`, `DEACTIVATED_BY_RESTAURANT` or `DEACTIVATED_BY_ADMIN`. `deactivationReasons` is an array of strings for the current admin deactivation, empty in other states.

| Method and path                       | Request body                | Purpose                       |
| ------------------------------------- | --------------------------- | ----------------------------- |
| `GET /v1/restaurant/profile`          |                             | Read the profile and settings |
| `PUT /v1/restaurant/profile`          | `{ "name": "MTOGO Kebab" }` | Update the display name       |
| `PUT /v1/restaurant/order-acceptance` | `{ "acceptsOrders": true }` | Update order acceptance       |
| `PUT /v1/restaurant/activation`       | `{ "active": true }`        | Update activation             |

- Errors use ProblemDetail. Invalid bodies return `400`. Missing authentication returns `401`, other roles receive `403` and a missing restaurant assignment returns `404`.
- Flyway adds the activation column with `ACTIVE` as the default for existing and new restaurants. Each write locks the restaurant row until the transaction ends, so concurrent writes to different settings preserve each other's changes.
- Keep profile, order acceptance and activation separate under `/v1/restaurant`. Menu management can add its own resources under the same role scope.

## Testing decisions

- `RestaurantManagementControllerTest` checks role access, ownership, required settings, name boundaries and public catalogue visibility through the real HTTP endpoints. CSV cases are `manage-access`, `update-profile-name` and `update-settings-fields`.
- `RestaurantManagementServiceTest` checks the activation decision table and persisted states through `update-activation-transition`. It uses the shared PostgreSQL container.
- `OrderServiceTest` adds a deactivated restaurant to `place-items`. `DashboardServiceTest` checks that the admin dashboard reports it as unavailable for orders.

## Out of scope

- The restaurant dashboard, tracked by [MTOGO-Frontend#66](https://github.com/Kanban4sem/MTOGO-Frontend/issues/66). Its profile and settings view can use this API alongside the existing restaurant order routes.
- Menu editing, [admin deactivation (#97)](https://github.com/Kanban4sem/MTOGO-Backend/issues/97) and [reactivation requests (#98)](https://github.com/Kanban4sem/MTOGO-Backend/issues/98).

## Further notes

The display name is the restaurant's only editable profile field in the current data model.

## Implementation notes

### Spec 1.0 - 2026-12-02 - #96

- **Built** — Role-protected profile and settings resources, a separate activation state, and catalogue, checkout and dashboard integration.
- **Deviations** — None.
- **Tests** — The cases listed above are in the change. The developer will run the tests and SonarQube checks.
- **Follow-up** — Sync the shared glossary terms as part of the linked frontend issue.

### Spec 2.0 - 2026-12-04 - #97

- **Built** — The restaurant management response includes reasons for the current admin deactivation.
- **Deviations** — None.
- **Tests** — `AdminRestaurantControllerTest` checks profile reasons for managers of the affected restaurant and a different restaurant.
- **Follow-up** — The restaurant manager frontend reads the reasons as part of [frontend issue #67](https://github.com/Kanban4sem/MTOGO-Frontend/issues/67).

## Changelog

| Version | Date       | Change                                                    | Issue |
| ------- | ---------- | --------------------------------------------------------- | ----- |
| 1.0     | 2026-12-02 | First version                                             | #96   |
| 2.0     | 2026-12-04 | Show admin deactivation reasons on the restaurant profile | #97   |

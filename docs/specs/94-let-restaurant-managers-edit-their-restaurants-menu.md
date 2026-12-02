# Let restaurant managers edit their restaurant's menu

**Version:** 1.0 · **Date:** 2026-12-02 · **Issue:** #94 · **Feature flag:** None, confirmed by the developer

## Acceptance criteria

Copied from [#94](https://github.com/Kanban4sem/MTOGO-Backend/issues/94).

- [ ] A restaurant manager can add, edit and make unavailable menu items on their own restaurant's menu
- [ ] A restaurant manager can't change another restaurant's menu
- [ ] Changes show on the menu customers see

## Behaviour

1. A restaurant manager can list, create and edit menus and items for their assigned restaurant. An admin can perform the same operations for any restaurant.
2. The management list includes inactive menus and unavailable items, even while the restaurant is deactivated or has paused order acceptance. Menus and their items are ordered by ID.
3. Setting a menu to inactive hides it from customers and stops new orders for its items. Setting an item to unavailable takes it off the public menu and stops new orders for that item. Reactivating a menu or item makes it visible and orderable again when the other visibility conditions are met.
4. A menu item retains its ID when edited or made unavailable. Existing orders retain the menu item reference and the name and price recorded on the order.

## API contract

All paths below are relative to `/v1/restaurant-management/restaurants/{restaurantId}/menus` and require a bearer token. A manager can get their restaurant ID from `GET /v1/restaurant/profile`.

| Method | Suffix                                  | Body                            | Success                            |
| ------ | --------------------------------------- | ------------------------------- | ---------------------------------- |
| GET    | —                                       | —                               | 200 with an array of managed menus |
| POST   | —                                       | Menu fields                     | 201 with the created managed menu  |
| PUT    | `/{menuId}`                             | Menu fields                     | 200 with the updated managed menu  |
| POST   | `/{menuId}/items`                       | Item fields                     | 201 with the created item          |
| PUT    | `/{menuId}/items/{itemId}`              | Item fields                     | 200 with the updated item          |
| PUT    | `/{menuId}/items/{itemId}/availability` | `available` (boolean, required) | 200 with the updated item          |

- Menu fields are `name`, `description` and `active` (boolean, required).
- Item fields are `name`, `description`, `price`, `imageUrl` and `available` (boolean, required). Price is a required nonnegative DKK amount with up to eight integer and two fractional digits. The required image reference has a maximum length of 500 characters and accepts a path starting with one slash from the frontend origin, or an HTTP(S) URL with a host and without user information.
- Names are required, have a maximum length of 100 characters and are trimmed on save. Descriptions are optional and have a maximum length of 500 characters. Omitting a description during a full update clears it.
- A managed menu adds `active` and the full `items` list to the existing menu response fields. The item shape matches the public item response and includes `id`, `name`, `description`, `price`, `imageUrl` and `available`.
- Errors use ProblemDetail. Invalid bodies or nonnumeric path IDs return 400. Missing or invalid authentication returns 401. Wrong roles and restaurant managers outside their assigned restaurant return 403. A missing restaurant or a menu or item outside its path's parent returns 404.

## Implementation decisions

- Role checks use the authenticated user. Menu and item lookups are scoped to their parent IDs. Each write locks the target restaurant before reading the records being changed, so concurrent partial and full edits are applied in sequence.
- The existing menu activity and item availability columns support editing and removal from the catalogue. The public catalogue and order checks use those fields.
- The generated OpenAPI contract follows the restaurant feature's existing Spring MVC and JPA structure from [ADR-004](../adr/004-backend-structure.md).

## Testing decisions

- `MenuManagementControllerTest` uses real HTTP requests and the shared PostgreSQL test container. The access and path CSVs cover role, restaurant assignment and resource ownership as decision tables and equivalence partitions.
- The menu, item and availability field CSVs cover validation with equivalence partitions and boundary values.
- A lifecycle test covers creating and editing a menu and item, publishing and hiding them, removing and restoring item availability, and preserving an existing order while refusing a new order for the unavailable item.

## Out of scope

- Physical deletion of menus or items, moving items between menus and uploading images.
- Frontend controls, tracked by [MTOGO-Frontend#64](https://github.com/Kanban4sem/MTOGO-Frontend/issues/64).

## Implementation notes

### Spec 1.0 - 2026-12-02 - #94

- Managers and admins can manage menus and items through the documented endpoints.
- Endpoint tests and CSV cases were added. The developer runs tests and formatting.

## Changelog

| Version | Date       | Change        | Issue |
| ------- | ---------- | ------------- | ----- |
| 1.0     | 2026-12-02 | First version | #94   |

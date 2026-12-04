# Let admins deactivate restaurants and contact their managers

**Version:** 1.0 · **Date:** 2026-12-04 · **Issue:** #97 · **Feature flag:** None

## Acceptance criteria

Copied from [issue #97](https://github.com/Kanban4sem/MTOGO-Backend/issues/97).

- [ ] Only admins can deactivate any restaurant, and a deactivation needs at least one reason
- [ ] A deactivation records the admin, the time and the reasons
- [ ] The restaurant manager can see the reasons for their restaurant's deactivation
- [ ] The dashboard shows the email and phone of each restaurant's managers
- [ ] A restaurant deactivated by an admin can't be reactivated by its restaurant manager

## Behaviour

1. An admin can deactivate an active restaurant or take over a restaurant's self-deactivation. The deactivation records the admin, the time and one or more reasons in the submitted order. A further admin deactivation returns `409` while the restaurant is already deactivated by an admin.
2. The deactivated restaurant leaves the customer catalogue and stops accepting new orders. Existing orders can continue. Its saved order acceptance setting is preserved.
3. Restaurant managers see the current deactivation reasons on their own restaurant's profile. An admin deactivation takes precedence over a manager's activation request.
4. The dashboard lists every restaurant's activation and manager contacts, including managers whose restaurant is deactivated. The phone number is `null` when absent from the profile.
5. A customer, delivery agent or restaurant manager can start a support conversation. An admin can start one with a specific active manager of the specified restaurant, including a deactivated restaurant. Each conversation starts open with its first message.
6. The account that owns the conversation and any admin can list, read and send messages in the conversation while it is open. Other accounts, including other managers of the same restaurant, receive `404` for direct access. Admins can list all conversations. Other accounts see only their own, across the roles of the same account.
7. An admin can close any conversation. A closed conversation and its messages remain readable by the same accounts. Both sides receive `409` if they try to send a message. Repeating closure returns the original closure details.

## Implementation decisions

### Restaurant API

| Method and path                                           | Request                                    | Success                                                                         |
| --------------------------------------------------------- | ------------------------------------------ | ------------------------------------------------------------------------------- |
| `POST /v1/admin/restaurants/{restaurantId}/deactivations` | `{ "reasons": ["Food safety violation"] }` | `201` with `id`, `restaurantId`, `adminId`, `deactivatedAt` and `reasons`       |
| `GET /v1/admin/dashboard`                                 | Existing `days` parameter                  | Existing response with `activation` and `managers` added to each restaurant row |
| `GET /v1/restaurant/profile`                              |                                            | Existing response with `deactivationReasons` added                              |

- Submit 1–10 non-blank free-text reasons of up to 1000 characters each. Surrounding whitespace is trimmed. An invalid ID or body returns `400`. A missing restaurant returns `404`.
- Each entry in `managers` has `userId`, `email` and nullable `phoneNumber`. The entries are ordered by user ID. Restaurants with zero managers return an empty array.
- All restaurant management responses include `deactivationReasons`. The array is empty when there is no recorded admin deactivation for the current activation.
- The restaurant feature owns the deactivation record and its reasons. It uses the restaurant row lock shared by manager writes so the audit record and activation change commit together. Older data keeps its activation state.

### Support API

| Method and path                                                                        | Who can use it                                 | Request                                                       | Success                           |
| -------------------------------------------------------------------------------------- | ---------------------------------------------- | ------------------------------------------------------------- | --------------------------------- |
| `POST /v1/support-conversations`                                                       | Customer, delivery agent or restaurant manager | `{ "subject": "Order question", "message": "Can you help?" }` | `201` and a conversation          |
| `POST /v1/admin/restaurants/{restaurantId}/managers/{managerId}/support-conversations` | Admin                                          | Same as above                                                 | `201` and a conversation          |
| `GET /v1/support-conversations`                                                        | Signed-in account                              | `page`, `size`                                                | `200` and a page of conversations |
| `GET /v1/support-conversations/{id}`                                                   | Conversation owner or admin                    |                                                               | `200` and a conversation          |
| `GET /v1/support-conversations/{id}/messages`                                          | Conversation owner or admin                    | `page`, `size`                                                | `200` and a page of messages      |
| `POST /v1/support-conversations/{id}/messages`                                         | Conversation owner or admin                    | `{ "message": "Thanks for your reply" }`                      | `201` and a message               |
| `PUT /v1/admin/support-conversations/{id}/closure`                                     | Admin                                          |                                                               | `200` and the closed conversation |

- A conversation has `id`, `userId` (its owner), nullable `restaurantId`, `subject`, `status` (`OPEN` or `CLOSED`), `createdAt`, `updatedAt`, nullable `closedAt` and nullable `closedByAdminId`. `updatedAt` records the most recent message or closure. Both opening routes return a `Location` header for the backend conversation URL. Manager conversations store the restaurant at creation.
- A message has `id`, `authorId`, `sender` (`USER` or `ADMIN`), `message` and `sentAt`. Subjects have up to 120 characters and messages have up to 4000 characters. Both must contain non-whitespace text and are trimmed at the edges. Timestamps use ISO-8601.
- The response for a list follows [ADR-013](../adr/013-paging-list-endpoints.md) with `items`, `page`, `size`, `totalItems` and `totalPages`. The default page is 1 and the default size is 10, with sizes from 1 to 50. Conversations are ordered by most recent activity, then descending ID. Messages are ordered by ascending ID.
- Errors use ProblemDetail. Invalid bodies, IDs and paging parameters return `400`. Missing authentication returns `401`. Disallowed roles receive `403`. A missing or inaccessible conversation, or a target who is not an active manager of the specified restaurant, returns `404`. Sending to a closed conversation returns `409`.
- The support feature owns conversations and messages. The first message commits with the conversation. Replies and closure use the same conversation row lock, so closure and sending a message have a single order.

## Testing decisions

- `AdminRestaurantControllerTest` uses the real API and PostgreSQL. The `deactivate` decision table and boundary values cover roles, prior activation, missing reasons, reason count and reason length. The end-to-end case checks the audit response, historical reasons on the profile, duplicate deactivation, manager reactivation, public catalogue visibility and dashboard contacts.
- `SupportControllerTest` uses the same seams. The `conversation-access` decision table covers the owner, admins, other accounts and unauthenticated requests. The `open-conversation-fields` rule set covers required subjects and messages and their length boundaries. The contact flow checks the target relationship, access within a restaurant, paging, closure ownership and replies after closing.

## Out of scope

- Frontend dashboard changes and the `/support/:id` page.
- Email, SMS and push notifications for support messages.
- Restaurant reactivation requests in [issue #98](https://github.com/Kanban4sem/MTOGO-Backend/issues/98).

## Further notes

The linked [frontend issue #67](https://github.com/Kanban4sem/MTOGO-Frontend/issues/67) covers the restaurant workflow. Extend it to include the support conversation view and sync the shared glossary, or link a separate frontend issue for the support inbox and conversation view.

## Implementation notes

### Spec 1.0 - 2026-12-04 - #97

- **Built** — Audited admin deactivation, manager profile reasons, dashboard contacts, and private support conversations with message history and admin closure.
- **Deviations** — None.
- **Tests** — The HTTP cases above are in the change. The developer will run the test suite and formatting checks.
- **Follow-up** — Frontend integration and glossary sync through the linked frontend work.

## Changelog

| Version | Date       | Change        | Issue |
| ------- | ---------- | ------------- | ----- |
| 1.0     | 2026-12-04 | First version | #97   |

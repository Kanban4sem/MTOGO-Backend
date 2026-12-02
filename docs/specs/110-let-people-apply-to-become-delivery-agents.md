# Let people apply to become delivery agents

**Version:** 2.0 · **Date:** 2026-12-02 · **Issue:** #110, amended by #112 · **Feature flag:** None

## Acceptance criteria

The current acceptance criteria come from [#112](https://github.com/Kanban4sem/MTOGO-Backend/issues/112).

- [ ] A customer can submit an application with a title and description while signed in. The application belongs to their account and uses its name and email.
- [ ] A customer can view their latest application and apply again after rejection. A pending application or an existing delivery-agent role prevents another submission, including concurrent submissions.
- [ ] Only admins can list and decide applications. Approving a customer's application grants the delivery-agent role and keeps their customer role, credentials, account ID and order history.
- [ ] Only a pending application can be decided. A rejection requires a reason. For customer applications, the reason and the notification are stored atomically with the decision.
- [ ] The customer can list their rejection notifications, open one by ID and mark it as read. Other accounts cannot read or change it.
- [ ] A customer who also has the delivery-agent role chooses a role after verifying their credentials. All role-scoped endpoints use that role for the session. Accounts with one role still log in in one step.
- [ ] Existing accounts and applications remain usable after the migration.

## Behaviour

1. A customer submits a title and description using an active customer session. The application stores the account ID and the contact details from the profile at submission time.
2. The latest application is selected by submission order. A pending application or delivery-agent role blocks submission with `409`.
3. Admins see applications in all statuses, newest first. Responses include ID, email, name, optional phone number, status, title, description and the rejection reason when present.
4. An admin decides a pending application once. Approval grants the customer the delivery-agent role. Rejection stores a reason and creates a notification for the owner. The customer can submit again after rejection.
5. The notification list is sorted by rejection time, newest first, then by ID. The detail includes the reason, and marking the notification read is idempotent. Unknown IDs and IDs belonging to another account return `404`.
6. Legacy records retain their original status and contact details, with null title and description. Approving a pending legacy application creates an account using the submitted credentials and defaults to Danish. An email conflict returns `409` and leaves the application pending. Rejection records the reason without notifying an account that merely shares the email.
7. Multi-role login and session authorization follow the [account spec](13-add-customer-accounts.md).

## Implementation decisions

| Method and path                                                        | Access   | Request                | Success                                |
| ---------------------------------------------------------------------- | -------- | ---------------------- | -------------------------------------- |
| `POST /v1/customer/delivery-agent-applications`                        | Customer | `title`, `description` | `201` with the application             |
| `GET /v1/customer/delivery-agent-applications/latest`                  | Customer |                        | `200` with the latest or `204` if none |
| `GET /v1/customer/delivery-agent-applications/notifications`           | Customer |                        | `200` with notification summaries      |
| `GET /v1/customer/delivery-agent-applications/notifications/{id}`      | Customer |                        | `200` with the notification and reason |
| `PUT /v1/customer/delivery-agent-applications/notifications/{id}/read` | Customer |                        | `204`                                  |
| `GET /v1/admin/delivery-agent-applications`                            | Admin    |                        | `200` with all applications            |
| `PATCH /v1/admin/delivery-agent-applications/{id}`                     | Admin    | `decision: APPROVED`   | `200` with the decided application     |
| `PUT /v1/admin/delivery-agent-applications/{id}/rejection`             | Admin    | `rejectionReason`      | `200` with the decided application     |

- Title, description and rejection reason are trimmed and required. Their limits are 120, 2,000 and 1,000 characters, respectively. Invalid input returns `400`.
- Submission locks the account and checks role membership and pending applications. A partial unique index enforces one pending application per account. A decision locks the application and persists the outcome and role grant or notification in one transaction.
- A rejection notification uses the application ID. It contains `applicationTitle`, `changedAt` in ISO-8601 and `read`. The detail also contains `rejectionReason`. Order notifications use their existing storage.
- Pending legacy applications carry the submitted BCrypt hash until they are decided. Either decision clears the application hash. API responses omit credentials.

## Testing decisions

- PostgreSQL integration tests exercise the customer and admin API with real account login. CSV cases cover access for every role and anonymous requests, application IDs and decision fields, and trimmed field length boundaries.
- Lifecycle scenarios cover concurrent submissions and decisions, resubmission after rejection, private notification read state, role-scoped sessions, account and order history preservation, and legacy approvals and conflicts.
- The Flyway upgrade test starts at V14 with persisted accounts and applications, then verifies their data after V15.

## Out of scope

- Public submissions and uploads. The frontend displays a mock attachment as part of the application review.
- Transport details and delivery areas.
- Frontend implementation. [Frontend issue #79](https://github.com/Kanban4sem/MTOGO-Frontend/issues/79)

## Further notes

Coordinate the glossary entry with the frontend team on the linked issue.

## Implementation notes

### Spec 1.0 - 2026-12-02 - #110

- **Built** — Public submission, admin listing and decisions, and transactional creation of delivery agent accounts on approval.
- **Deviations** — None.
- **Tests** — Added `DeliveryAgentApplicationControllerTest` and its CSV cases. Execution is pending.
- **Follow-up** — Frontend integration and the shared glossary update belong with frontend issue #79. The shared glossary update is proposed for that issue.

### Spec 2.0 - 2026-12-02 - #112

- **Built** — Customer applications, admin approval and rejection, private rejection notifications, legacy application handling and coordinated replacement of the public submission route.
- **Tests** — `CustomerDeliveryAgentApplicationControllerTest`, `AdminDeliveryAgentApplicationControllerTest` and `LinkDeliveryAgentApplicationsToCustomersTest`. Execution is pending.
- **Follow-up** — Release with [frontend #79](https://github.com/Kanban4sem/MTOGO-Frontend/issues/79) and sync the shared glossary entry there.

## Changelog

| Version | Date       | Change                                                         | Issue |
| ------- | ---------- | -------------------------------------------------------------- | ----- |
| 1.0     | 2026-12-02 | First version                                                  | #110  |
| 2.0     | 2026-12-02 | Customer applications, role grants and rejection notifications | #112  |

# Let people apply to become delivery agents

**Version:** 1.0 · **Date:** 2026-12-02 · **Issue:** #110 · **Feature flag:** None

## Acceptance criteria

Copied from #110. The issue is the source. Update the issue before updating this copy.

- [ ] A visitor without an account can apply to become a delivery agent
- [ ] Only admins can list, approve or reject applications
- [ ] An approved application creates a delivery-agent account the applicant can log in with
- [ ] A rejected application creates no account
- [ ] An applicant can't log in as a delivery agent before their application is approved

## Behaviour

1. A visitor submits their first name, last name, email, phone number, password and password confirmation. All six fields are required. The password follows the account password rules and the confirmation must match.
2. An email is normalized to lowercase. An email already used by an account or a pending application is unavailable for another application.
3. An admin can list applications in all statuses, newest first. Each result contains the ID, email, first name, last name, phone number and status.
4. Approval of a pending application creates an active account with the delivery-agent role, the submitted contact details and Danish as the preferred language. The applicant can log in with the email and password supplied when applying.
5. If the email becomes unavailable between submission and approval, the application stays pending and the admin can reject it. Customer registration can still use an email from a pending application.
6. Rejection closes a pending application without creating an account. The applicant can submit a new application if their email is available.
7. Once an application is approved or rejected, its decision is final.

## Implementation decisions

| Method and path                                    | Access | Request                                                                        | Success                             |
| -------------------------------------------------- | ------ | ------------------------------------------------------------------------------ | ----------------------------------- |
| `POST /v1/delivery-agent-applications`             | Public | `firstName`, `lastName`, `email`, `phoneNumber`, `password`, `confirmPassword` | `201` with an empty body            |
| `GET /v1/admin/delivery-agent-applications`        | Admin  | —                                                                              | `200` with an array of applications |
| `PATCH /v1/admin/delivery-agent-applications/{id}` | Admin  | `decision` of `APPROVED` or `REJECTED`                                         | `200` with the decided application  |

- The API returns `400` for invalid input, `404` for an unknown positive application ID and `409` for application or account conflicts. Admin requests require bearer authentication and the admin role.
- The user feature stores applications separately from accounts. The Flyway migration enforces one pending application per normalized email. Approval locks the application row and creates the user and records the decision in the same transaction. The existing unique account email constraint protects concurrent account creation.
- The application stores a BCrypt hash while pending. Approval transfers the hash to the new account. Either decision removes the hash from the application. API responses contain no password fields.

## Testing decisions

- Use HTTP integration tests with PostgreSQL and real account login, following `UserControllerTest`.
- `review-access` covers anonymous requests and all four roles. `decide-lifecycle` covers login before and after each decision, resubmission and a second decision.
- `decide-input` and `submit-fields` cover input partitions and field length boundaries. Dedicated scenarios cover a normalized duplicate email and a customer account created before approval.

## Out of scope

- Applicant notifications, a public status endpoint and rejection reasons.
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

## Changelog

| Version | Date       | Change        | Issue |
| ------- | ---------- | ------------- | ----- |
| 1.0     | 2026-12-02 | First version | #110  |

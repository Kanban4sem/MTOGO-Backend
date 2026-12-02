# Validate addresses against the Danish address register

**Version:** 1.0 · **Date:** 2026-12-02 · **Issue:** #111 · **Feature flag:** None

## Acceptance criteria

Copied from #111. The issue is the source: change the issue first, then this copy.

- [ ] An order to an address without a house number is refused, and the error names the street field
- [ ] An order to an address the address register doesn't know is refused, and the error names the street field
- [ ] An order whose postal code differs from the register's postal code for the address is refused, and the error names the postal code field
- [ ] An order to a real Danish address is accepted, and its city is the register's name for the postal code
- [ ] When the address register can't answer within 2 seconds or refuses the call, an order to an address with a house number is accepted unchecked, and the backend logs and counts it
- [ ] Saving or changing a delivery address follows the same rules as an order
- [ ] Registration refuses a postal code the register doesn't know, and a country other than Denmark
- [ ] The live API key is read from the environment and is never sent to the browser
- [ ] Without the key, the backend checks only the house number
- [ ] The tests and the load test run without calling the real API

## Behaviour

### Delivery addresses

1. A customer who places an order with a newly entered delivery address has it checked before the payment.
2. A customer who saves or changes a saved delivery address has it checked before it is saved.
3. A delivery address whose street has no house number is refused, and the error names the street field. A house number is a number from 1 to 999 after the street name and before any comma, optionally followed by a letter, as in `Nørregade 10` or `Nørregade 10B`. `Nørregade, 10` has no house number.
4. Floor and door may follow the house number after a comma, as in `Nørregade 10, 2. th`. They are kept as the customer entered them and are not checked.
5. A delivery address with a house number is checked against the address register by its street, house number, postal code and city.
6. A delivery address the address register matches with certainty or with small differences is accepted.
7. A delivery address the address register doesn't know, or matches only with uncertainty, is refused, and the error names the street field.
8. A delivery address the address register matches with a different postal code is refused, and the error names the postal code field.
9. An accepted delivery address gets the address register's name for its postal code as its city, whatever city the customer entered. The street is kept as the customer entered it.
10. An order that uses a saved delivery address or the profile default is not checked again. Addresses saved before #111 stay as they are.
11. A customer who saves an entered delivery address as the profile default at checkout saves the checked address.

### Registration

1. A customer who registers with a postal area has its postal code checked against the address register.
2. A postal code the address register doesn't know is refused, and the error names the postal code field.
3. An accepted postal area gets the address register's name for the postal code as its city.
4. A postal area in any country other than Denmark is refused, and the error names the country field. `Denmark` and `Danmark` are accepted, ignoring case and surrounding spaces, and stored as `Denmark`.
5. A postal code that isn't four digits is refused, and the error names the postal code field. Spaces around it are ignored.
6. Registration without a postal area is not checked. Postal code, city and country must still be supplied together.
7. A registration with an email that already has an account is refused before the postal code is checked against the address register, so it spends no lookup. Postal code, city and country supplied together (Registration 6) is checked before the email, as before #111.

### When the register can't answer

1. When the address register doesn't answer within 2 seconds, answers with an error, answers without what the check needs, refuses the key or answers that the quota is used up, an address that passes the house-number rule is accepted unchecked, with the city the customer entered.
2. Each address accepted unchecked is logged as a warning and counted in a metric.
3. Only an address register that answers "no such address" or "no such postal code" refuses an address.

### Environments

1. The backend checks addresses against the address register only when the live API key is set. Without it, the backend logs once at startup that the register check is off, and checks only the house number.
2. The live API key is never sent to the browser and never appears in a response, a log line or an error.
3. Only stage has the live API key. Prod, local development and CI run without it.
4. During the load-test window, stage's backend runs without the live API key, so the load test never calls the address register. The window script stops before k6 starts when the backend has not logged that the register check is off.
5. Tests never call the real address register.

## Implementation decisions

- **ADR:** [ADR-012](../adr/012-address-register.md) records the dependency on DanskAdresseAPI, failing open, where the keys live and the frontend's direct calls with a pub key. It is Accepted.
- **Interface:** the address feature's domain gets an `IAddressRegister` interface with two questions: check a delivery address (street with house number, postal code, city) and check a postal code. Each answers with one of: matched (with the register's postal code and its name), unknown, can't answer (with the reason, for the warning), or not checked. Only the "register off" implementation answers not checked, so the service can accept the address without a warning or a count. The rest of the backend depends only on this interface. The service takes the paths of the street and postal code fields in the request as `AddressFieldPaths`, so a refusal names the field the customer fixes. Each request DTO declares its paths, so the domain holds no request paths.
- **Implementations:**
  - The DanskAdresseAPI adapter, used when the key is set. A delivery address goes to `GET /dawa/datavask/adgangsadresser` with `betegnelse` built from the street up to the comma, the postal code and the city. Category A or B with one best result is a match, and C or no result is unknown. An answer without a category, or a match without its postal code or the postal code's name, is "can't answer". A postal code goes to `GET /dawa/postnumre/{nr}`, where `404` is unknown and an answer without the postal code's name is "can't answer". The adapter maps DAWA's Danish field names to English names with `@JsonProperty`. The adapter sends `Authorization: Bearer <key>` and uses Spring's `RestClient` with a connect and read timeout of 2 seconds. A timeout, a connection error, a `401`, a `429` or a `5xx` is "can't answer". The base URL is `https://api.danskadresseapi.dk`.
  - A "register off" implementation, used without a key, which always answers "not checked".
  - A fake in the test code, used by service and endpoint tests, which answers what each test sets up.
- **Configuration:** `app.address-register.api-key=${ADDRESS_REGISTER_API_KEY:}`, `app.address-register.base-url` and `app.address-register.timeout=2s` in `application.properties`. Only the key comes from the environment. A blank key counts as no key. `.env.example` lists the key empty.
- **Rules in the address feature:** one service in the address feature applies Delivery addresses 5 to 9, Registration 1 to 3 and the first sentence of 6, and When the register can't answer 1 to 3. It is called by the order service, the saved delivery address service and the user service. The user service checks that the postal area is supplied together before the duplicate-email check, as before #111, and calls the address service after it (Registration 7). Mappers stay conversions only, and a seeded user's postal area is mapped without the check.
- **House number:** a Bean Validation `@Pattern` on `street` in the `DeliveryAddress` of PlaceOrderDTO and in SaveDeliveryAddressDTO, with the message "must contain a house number from 1 to 999 after the street name". The street name before the house number holds no comma. The existing `@NotBlank` and `@Size(max = 100)` stay.
- **Country at registration:** a Bean Validation `@Pattern` on `country` in RegisterUserDTO that accepts `Denmark` or `Danmark`, ignoring case and surrounding spaces. The user feature stores `Denmark`.
- **Postal code at registration:** a Bean Validation `@Pattern` on `postalCode` in RegisterUserDTO that accepts four digits, ignoring surrounding spaces. Like the country rule, it accepts a blank value, so a partial postal area still gets the "supplied together" error. The existing `@Size(max = 20)` stays.
- **Errors:** `BadRequestException` can carry a list of broken rules, rendered as the same `errors` array (`field`, `message`) that Bean Validation errors have, sorted by `field`. A refusal from the address register answers `400` with its own `detail` and one entry: `deliveryAddress.street` or `deliveryAddress.postalCode` in an order, `street` or `postalCode` for a saved delivery address, and `postalCode` at registration. The coding standards' Error handling section is amended: a `400` from `BadRequestException` may carry `errors`. The coding standards get a new version and changelog row for #111.
- **API contract:** no new paths, DTOs or status codes. New `400` cases on `POST /v1/orders`, `POST` and `PUT /v1/users/me/delivery-addresses[/{id}]` and `POST /v1/users`. The city in responses can differ from the city sent. Swagger's `@Schema` on `street` and `city` describes the house number and the city normalisation, and on the registration `postalCode` the four-digit rule. The frontend side is Kanban4sem/MTOGO-Frontend#80, with the decisions in a comment there.
- **Metric:** a counter `mtogo.addresses.unchecked`, counting addresses accepted without the register check because the register couldn't answer. The service logs the warning and counts it. It is not counted while the register is off, when the answer is "not checked".
- **Schema:** no migration. Neither the DAR id nor an "unchecked" mark is stored.
- **Deployment:** stage's `.env` next to `compose.yml` holds `ADDRESS_REGISTER_API_KEY`. `compose.yml` passes it to the backend with `ADDRESS_REGISTER_API_KEY: ${ADDRESS_REGISTER_API_KEY:-}`. Prod's `.env` leaves it out.
- **Load test:** the window script starts stage's backend for the run with `ADDRESS_REGISTER_API_KEY=` set in its own environment, which wins over `.env`. It then checks the backend's log for the "register check off" line before it prints `Start k6 now`, and stops if the line is missing. The restore starts the backend normally, so the key is back after the window. The k6 address `Load Test Street 1` passes the house-number rule and needs no change.
- **Documentation:** [docs/deployment.md](../deployment.md) says where stage's key lives and that prod has none. [docs/local-development.md](../local-development.md) says how a developer uses their own key, and that the quota is shared. [docs/load-testing.md](../load-testing.md) describes the window script's check and warns that a smoke run against a local backend with a key spends that key's quota.
- **Feature flag:** none. The work is finished when it is merged, and the key decides per environment where the register is checked.

## Testing decisions

- **Adapter** (`DanskAdresseApiRegisterTest`, `MockRestServiceServer`, no database): `check-delivery-address` with EP over category A, B and C, no result, a match with another postal code, no category, and a match without its address, postal code or name; `check-postal-code` with a known postal code, a known postal code without its name, and `404`; `register-unavailable` with `401`, `429`, `500`, a connection error and a response slower than the timeout, each read as "can't answer". Ordinary tests check the `Authorization: Bearer` header and the `betegnelse` without floor and door.
- **Configuration** (`ApplicationContextRunner`): `address-register-key` with EP over the key set, blank and unset, checking which implementation is created. `address-register-properties` with EP over the base URL and the timeout, where a blank base URL, an empty timeout and a timeout that isn't a duration stop the backend at startup.
- **Address service** (`AddressServiceTest`, plain JUnit with the fake register and a `SimpleMeterRegistry`, since the rules need no database): `check-delivery-address` with EP over the register's answer (match, match with another postal code, unknown, can't answer, not checked), and `check-postal-area` with EP over the answers that apply to a postal code and no postal area. They check the city, the refused field, and that the `mtogo.addresses.unchecked` counter rises only on "can't answer", not on "not checked".
- **Service, delivery addresses** (`OrderServiceTest` and `CustomerDeliveryAddressServiceTest`, `@SharedDatabase`, the fake register): one CSV per test, since a CSV file belongs to one test method. The register's answers are tested in the address service, so these tables only combine an accepted or refused check with what the caller does. `place-delivery-address-register` is a decision table of where the address comes from (entered, entered and saved as the default, saved id, default) × accepted or refused. For a saved address or the default the answer doesn't matter, so one row with a refusing register proves through the result that it isn't checked. `save-delivery-address-register` is creating or changing a saved delivery address × accepted or refused. They check the stored city and the refused field. A refused order leaves no order, order line or address and no payment.
- **Service, registration** (`UserServiceTest`, `@SharedDatabase`, the fake register): `register-postal-area` is a decision table of accepted or refused × a complete, partial or no postal area × a duplicate email. It checks the stored city and country, that a duplicate email is refused before the register check, and that a partial postal area is refused before the duplicate email.
- **Endpoint** (`OrderControllerTest`, and `UserControllerTest`, which holds the tests of the saved delivery address endpoints, REST Assured, `@SharedDatabase`, the fake register):
  - Extend `place-fields` and `save-delivery-address` with EP and BVA on the house number: no number, `0`, `1`, `2`, `998`, `999`, `1000`, `10B`, `10, 2. th`, a number after a comma and a number before the street name. Existing valid rows get a house number.
  - Extend `register-fields` with EP on `country`: `Denmark`, `denmark`, `Danmark`, `Sweden`, and with EP and BVA on `postalCode`: three, four and five digits and letters. `register-lengths` keeps its length boundaries with a valid postal code padded with spaces.
  - One register refusal per rule set proves the `400` with `errors[].field`, as the coding standards ask for one invalid case per service rule set: `deliveryAddress.street` for an order, `street` for a saved delivery address, `postalCode` at registration.
- **Prior art:** `MockPaymentProvider` and its test for an outside system behind an interface, `place-delivery-address.csv` for the address decision table, and `AppPropertiesTest` for configuration.
- **Manual checks:**
  - Locally with a developer's own key: a real address is accepted with the register's city, an unknown street is refused, and a wrong postal code is refused. Record the vendor's response shape if it differs from the stub.
  - On stage during the load-test window: the backend logs that the register check is off before `Start k6 now`, and the vendor dashboard shows the same call count before and after the run.
- CSV files live under `testcases/address/<class-under-test>/`, `testcases/order/<class-under-test>/` and `testcases/user/<class-under-test>/`.

## Out of scope

- Address suggestions while typing, the data credit and the views' error messages: Kanban4sem/MTOGO-Frontend#80.
- Restaurant addresses: #95.
- Storing the DAR id or marking unchecked addresses.
- Checking addresses saved before #111, or saved addresses again when they are used.
- A key on prod, a paid plan and an uptime promise.
- Checking floor and door.

## Further notes

This supersedes #45, which is closed. The vendor's facts were checked against danskadresseapi.dk on 2026-12-02. The response schema for `datavask` wasn't in the documentation read, so the adapter follows DAWA's schema, which the vendor states it copies field by field, and the manual check confirms it. Spec 15 (delivery addresses at checkout) and spec 13 (the postal area at registration) point here for the address rules.

## Implementation notes

<!-- Written by /mtogo-implement and /mtogo-review. -->

### Spec 1.0 - 2026-12-02 - #111

- **Built:** `IAddressRegister` in the address feature, answered by `DanskAdresseApiRegister` when `ADDRESS_REGISTER_API_KEY` is set and by `SwitchedOffAddressRegister` otherwise, which `AddressRegisterConfig` chooses and which logs `Address register check is off` once at startup. `AddressService` applies the delivery address and postal area rules for the order service, the saved delivery address service and the user service, logs and counts `mtogo.addresses.unchecked`, and refuses with a `BadRequestException` that names the field in `errors` at its path from `AddressFieldPaths`, which `PlaceOrderDTO`, `SaveDeliveryAddressDTO` and `RegisterUserDTO` declare. The user service runs `AddressValidator` before the duplicate-email check and the address service after it. The house number, the registration postal code and the country are Bean Validation rules, and the street rule and the city's API description are shared through `AddressFieldRules`. The adapter maps DAWA's Danish JSON names to English record fields and reads an incomplete answer as "can't answer". Seeded users' postal areas go through `UserMapper.toSeededEntity` without the check. `compose.yml` passes the key, the load-test window starts stage's backend without it and stops unless the backend logged that the check is off, and the coding standards are at 11.0. ADR-012 is Accepted.
- **Deviations:**
  - The interface is `IAddressRegister`, following the coding standards' naming rule.
  - The API description of `city` is the same in all three requests: "Replaced by the address register's name for the postal code when the register checks it".
  - The register gives a fourth answer, "not checked", so the service can tell a register that is off from one that can't answer. Agreed with the developer and written into this spec.
  - The tests of the saved delivery address endpoints are in `UserControllerTest`, where they already were, since `CustomerDeliveryAddressControllerTest` doesn't exist. The house number BVA also covers `2` and `998`, the nearest values inside each boundary.
  - Seeded users' postal areas are written in the code and are not checked, so a start never spends the register's quota.
  - The country and postal code rules accept a blank value, so a partial postal area still gets the "supplied together" error.
  - The adapter reads the first `datavask` result's `adresse`. Only `404` from `postnumre` is unknown. A postal code that isn't four digits is refused by Bean Validation before the register is asked.
- **Tests:** `AddressServiceTest` (`check-delivery-address`, `check-postal-area`), `DanskAdresseApiRegisterTest` (`check-delivery-address`, `check-postal-code`, `register-unavailable`, and a silent local socket for the real timeout), `AddressRegisterConfigTest` (`address-register-key`, `address-register-properties`), `OrderServiceTest` (`place-delivery-address-register`), `CustomerDeliveryAddressServiceTest` (`save-delivery-address-register`), `UserServiceTest` (`register-postal-area`), `OrderControllerTest` (`place-fields` and one refusal) and `UserControllerTest` (`save-delivery-address`, `register-fields`, `register-lengths` and two refusals). `FakeAddressRegister` in `mtogo.testsupport` is a primary bean in every Spring test, set back before each test by `FakeAddressRegisterReset`, and the test properties empty the key. The manual checks above are for the developer.
- **Follow-up:** None.

## Changelog

| Version | Date       | Change        | Issue |
| ------- | ---------- | ------------- | ----- |
| 1.0     | 2026-12-02 | First version | #111  |

# ADR-012: Address Register

## Status

Accepted — [#111](https://github.com/Kanban4sem/MTOGO-Backend/issues/111)

## Context

Addresses were only checked for their format, so orders reached delivery agents with streets without a house number and postal codes that don't exist. Denmark's address register (DAR) knows every real address. DAWA, its free public API, has closed. [DanskAdresseAPI](https://danskadresseapi.dk) offers the same endpoints and JSON as DAWA, with an API key. Its free Hobby plan allows 1,000 calls a month per account and 5 a second, counts every authenticated call, answers `429` when the quota is used up and promises no uptime. A live key must stay on a server. A pub key works only from the domains registered on it and may be used in a browser. The data is CC BY 4.0, crediting Klimadatastyrelsen.

## Decision

- The backend checks every address a customer enters against the address register through DanskAdresseAPI: a one-time delivery address in an order, a saved delivery address when it is saved or changed, and the postal area at registration. An order that uses a saved address is not checked again.
- A delivery address is real when `datavask/adgangsadresser` matches its street, house number and postal code with category A or B. Floor and door are not checked. A postal code at registration is real when `postnumre` knows it. The register's name for the postal code replaces the city the customer entered.
- The backend refuses a street without a house number by its own format rule, before and without the register.
- **Fail open:** when the register doesn't answer within 2 seconds, answers with an error, answers without what the check needs or refuses the call, such as `429` for a used-up quota, the address is accepted unchecked. The backend logs a warning and counts a metric. Only a register that answers "no such address" refuses an address.
- The live key is read from `ADDRESS_REGISTER_API_KEY`. Without it, the backend checks only the house number. Only stage has the key. Prod, local development and CI run without it. The load-test window starts stage's backend without the key, so the load test never calls the register.
- One `IAddressRegister` interface in the address feature hides the API. Tests use a fake, and the adapter is tested against Spring's mock HTTP server, `MockRestServiceServer`.
- The frontend suggests addresses by calling DanskAdresseAPI's autocomplete itself, with a pub key limited to the stage domain and localhost, and shows the data credit ([MTOGO-Frontend#80](https://github.com/Kanban4sem/MTOGO-Frontend/issues/80)).

## Alternatives

- **Fail closed:** refusing addresses while the register can't answer stops ordering whenever an outside service stops or the quota runs out.
- **A seeded list of postal codes** ([#45](https://github.com/Kanban4sem/MTOGO-Backend/issues/45)): catches a wrong postal code, but not a street or house number that doesn't exist.
- **Suggestions through a backend endpoint:** keeps the frontend's HTTP rules as they are, but adds an endpoint and spends the same quota.
- **A paid plan:** gives more calls and an uptime promise, at a monthly cost the project doesn't need yet.
- **Storing the DAR id:** nothing reads it yet.

## Consequences

- An address can be stored unchecked while the register can't answer, and nothing marks it as unchecked.
- Prod checks only house numbers until it gets a key.
- Stage's backend, the frontend's suggestions and every developer who sets a key share one account's quota. A run that spends it makes the backend accept addresses unchecked until the next month.
- The frontend depends on DanskAdresseAPI directly, outside the OpenAPI contract.

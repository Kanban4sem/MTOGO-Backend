# Seed demo data for local development

**Version:** 1.0 · **Date:** 2026-12-01 · **Issue:** #104 · **Feature flag:** None

## Acceptance criteria

Copied from #104. The issue is the source: change the issue first, then this copy.

- [x] With `SEED_CUSTOMER_PASSWORD` and `SEED_DELIVERY_AGENT_PASSWORD` set, starting with the `local` and `demo` profiles seeds the demo data, and `docs/local-development.md` says how to run it and how to reset it
- [ ] With `SPRING_PROFILES_ACTIVE=demo` and the seed passwords set, stage seeds the demo data on its next start, as described in `docs/deployment.md`
- [x] At least 10 restaurants with menus, including one that doesn't accept orders and one with no orders
- [x] At least one order is placed in every 24-hour window of the last 365 days, so each longer dashboard period has more orders placed than a shorter one
- [x] Every order is placed between 10:00 and 23:00 Copenhagen time
- [x] Open orders in each status (Placed, Accepted, Ready and PickedUp), and delivered and rejected orders
- [x] Delivered orders have a time for each step, so every average time on the dashboard has a value. Acceptance takes at most 5 minutes
- [x] Delivered orders have a commission and service fee calculated by ADR-009, including at a restaurant with its own scale
- [x] Orders come from 25 customers and are delivered by 8 delivery agents, and each new restaurant has a restaurant manager. Each of them logs in with their role's seed password
- [x] Without the customer or delivery-agent seed password, no demo data is seeded, and the backend logs why
- [x] Restarting doesn't duplicate the demo data
- [x] `deploy.sh` refuses a prod deployment whose `backend.env` activates the `demo` profile
- [x] Tests and production don't get the demo data

## Behaviour

1. The backend seeds the demo data on startup only when the `demo` profile is active. Locally it runs with the `local` and `demo` profiles. On stage it runs with `demo` alone.
2. Without the `demo` profile, the backend seeds no demo data, whatever seed passwords are set.
3. Demo data is seeded after the seeded users from #52, and before the backend accepts requests.
4. When the customer or the delivery-agent seed password is unset or blank, the backend seeds no demo data and logs which password is missing.
5. When only the restaurant seed password is unset or blank, the backend seeds the demo data without the demo restaurant managers and logs that it skipped them.
6. A seed password that breaks the password rules stops the startup, as for the seeded users.
7. When any demo restaurant already exists, the backend seeds nothing and logs that the demo data is already present. Restarting never duplicates the demo data, and it never repairs demo data that someone has partly deleted.
8. All demo data is seeded together or not at all.
9. The demo data is the same on every machine, apart from its times, which are relative to when it was first seeded, and the orders at either end of the 365 days, which depend on the time of day.
10. Seeding finishes within 30 seconds, so a stage deployment waiting for the backend to be healthy doesn't time out.

11. The demo data has 10 restaurants: MTOGO Kebab, MTOGO Bakery, and 8 new restaurants serving pizza, sushi, burgers, Thai, Indian, Mexican, salads and café food.
12. Each new restaurant has a menu with 5 to 10 menu items, with Danish names and descriptions.
13. One new restaurant doesn't accept orders, and one new restaurant has no orders.
14. MTOGO Closed Restaurant from the `local` profile doesn't count towards the 10, because the demo data doesn't depend on `local`.

15. The demo data has 25 customers: the seeded `customer@mtogo.example` and `customer2@mtogo.example` to `customer25@mtogo.example`.
16. The demo data has 8 delivery agents: the seeded `agent@mtogo.example` and `agent2@mtogo.example` to `agent8@mtogo.example`.
17. Each new restaurant has one restaurant manager, such as `pizza@mtogo.example`, so with `kebab@` and `bakery@` there are 10 restaurant managers.
18. Every demo user logs in with their role's seed password and gets their role.
19. A demo user whose email already exists is left unchanged and logged as skipped, like the seeded users. When that user has another role, it takes no part in the demo orders in the demo user's place.
20. Some customers have many orders. One delivery agent has no deliveries in the current month, so their delivery bonus for it is 0.00 DKK.

21. The demo data has about 2,500 orders placed over the last 365 days, with more orders in recent months than in earlier ones.
22. At least one order is placed in every 24-hour window of the last 365 days.
23. Every order is placed between 10:00 and 23:00 Copenhagen time, mostly around lunch and dinner.
24. An order has 1 or more order lines from one restaurant's menu, with quantities from 1 to 3, and the menu item's name and price as its unit price. Its order total is the sum of its order lines.
25. Every order has its own delivery address in the Copenhagen area.
26. Orders arrive through all three order channels: website, app and telephone.
27. About 5% of the orders are rejected. A rejected order has a Placed and a Rejected status change, and no delivery agent.
28. About 10 orders are open, with at least one in each of Placed, Accepted, Ready and PickedUp. At least one order in Ready is an unassigned order.
29. Every other order is delivered and has a status change for Placed, Accepted, Ready, PickedUp and Delivered.
30. The acceptance time is 1 to 5 minutes, the preparation time 10 to 30 minutes, the pickup time 2 to 15 minutes and the transit time 10 to 35 minutes.
31. Some orders are delivered at or after 22:00 Copenhagen time, so the delivery bonus supplement for late deliveries shows.
32. Every order in PickedUp or Delivered, and every order in Ready that is not an unassigned order, is assigned to a delivery agent.

33. One new restaurant has its own commission scale.
34. When the default sales tier is the only one, the demo data adds a sales tier from 20,000 DKK in 30-day sales. When an admin has set other sales tiers, they are left unchanged.
35. Every delivered order has the commission and service fee that ADR-009 gives at its delivery time: its restaurant's own scale, or the sales tier its restaurant's sales in the 30 days before the delivery reach. Those sales include the deliveries already in the database, such as stage's own orders.

36. About 40% of the delivered orders have feedback, with ratings from 1 to 6, mostly from 4 to 6.
37. Every status change older than one day is marked as a read order notification. Newer ones are unread.

38. Tests never get the demo data, because no test activates the `demo` profile except the tests of the demo data itself.
39. Prod never gets the demo data. Prod doesn't activate the `demo` profile, and prod sets no seed passwords.
40. A prod deployment refuses to run while prod's `backend.env` activates the `demo` profile, alone or with other profiles.
41. Stage gets the demo data when its `backend.env` sets `SPRING_PROFILES_ACTIVE=demo` and the backend restarts. Stage's existing data stays alongside the demo data.

## Implementation decisions

- **Profile:** a new `demo` Spring profile. It adds no Flyway location and no properties, so it works alone on stage and together with `local` locally. Plain `local` is unchanged.
- **Seeding:** a demo data seed service in the server package, like the startup step from #52. It creates the demo restaurants, menus, users, commission scale and sales tier through the existing features' domain types, services and repositories, and writes the orders through a batch repository in the order feature (see **Speed**). It calls the commission service with the service's request DTOs, as a controller does. The demo users share the seeded users' `SeededUser` type and seeding, and the demo feedback is built with `OrderFeedback`'s constructor, so both are public. The seed service is a bean only in the `demo` profile. The seed initializer from #52, renamed from user seed initializer because it now seeds both, runs it on every startup right after the seeded users, when the bean exists, because Spring calls `SmartInitializingSingleton` beans in registration order and ignores `@Order`. Users are created through the user feature's seeding, so the password rules and ADR-006 apply. The password is hashed once per role.
- **Credentials:** [ADR-006](../adr/006-seeded-user-credentials.md). Demo users' emails, names and phone numbers are committed. Their passwords are the seed passwords from the environment. Demo phone numbers continue the `+45000000xx` series, which no Danish subscriber can have.
- **Generation:** a `java.util.Random` with a fixed seed decides the menus, the orders, their times and their feedback. "Now" comes from the order feature's `Clock` bean, so tests replace it with a fixed clock. Times are generated in Europe/Copenhagen and stored as instants. The generator works forwards from 365 days ago, so the 30-day sales for each delivery are known when its commission is calculated.
- **Already seeded:** the demo data is present when any restaurant with a demo restaurant name exists. The whole seeding runs in one transaction.
- **Commission:** each delivered order's amounts come from the commission feature's existing calculation, with the restaurant's sales from the deliveries already in the database and the generated orders delivered in the 30 days before. The sales tier is added only when the default sales tier is the only one. Follows [ADR-009](../adr/009-commission-and-service-fee.md).
- **Speed:** orders, order lines, delivery addresses, status changes and feedback are written in batches, through Hibernate JDBC batching for the seed or `JdbcTemplate.batchUpdate`, so the seeding fits the 30-second budget on stage.
- **Images:** demo menu items reuse the two existing menu image paths, because the frontend has no other menu images.
- **Prod guard:** `deploy.sh` refuses a prod deployment while prod's `backend.env` sets `SPRING_PROFILES_ACTIVE` to a value that contains `demo` as a profile, next to the existing `SEED_*_PASSWORD` guard. It takes effect once the new `deploy.sh` is installed on the droplet, as in #11.
- **Documentation:**
  - `docs/local-development.md` gets a _Demo data_ section with:
    - the run command `./mvnw spring-boot:run -Dspring-boot.run.profiles=local,demo`
    - the seed passwords it needs, and the admin seed password to see the dashboard
    - that restaurant managers left out on the first start are not added later
    - the demo users
    - how to reset the demo data by recreating the local database
  - `docs/deployment.md` gets a _Demo data on stage_ guide covering:
    - adding `SPRING_PROFILES_ACTIVE=demo` to `/opt/mtogo/stage/backend.env`
    - restarting the backend with `docker compose up -d backend` as `deploy`
    - checking that it worked: the log line, and a demo login
    - how long the first start takes
    - that stage's existing data stays
    - that prod must never set the profile
  - `deploy/backend.env.example` notes that `SPRING_PROFILES_ACTIVE=demo` is for stage only.
- **API:** no change to paths, DTOs or status codes. No frontend issue is needed for the API.
- **ADRs and glossary:** no new ADR and no new glossary term. The decisions here are cheap to reverse and follow ADR-006 and #52.
- **Architecture:** follows [ADR-004](../adr/004-backend-structure.md).

## Testing decisions

All database tests use `@SharedDatabase`, real collaborators and no mocks. Prior art: `UserSeedServiceTest`, `SeedInitializerTest` (until #104 `UserSeedInitializerTest`) and `SeedOrderConflictsDisabledTest`.

- **Demo data seed service, seed method:** a decision table over the customer, delivery-agent and restaurant seed passwords, each set or blank. The outcomes are: demo data seeded, demo data without restaurant managers, or nothing seeded with a log line naming the missing password; `seed-passwords`. Covers behaviours 4 and 5.
- **Demo data seed service, scenarios with a fixed clock:**
  - **Restaurants:** at least 10 with menus, one that doesn't accept orders and one with no orders (behaviours 11–13).
  - **Orders over time:** an order placed in every 24-hour window of the 365 days before the clock (behaviour 22), every placed time between 10:00 and 23:00 Copenhagen time (behaviour 23), and more orders placed in each longer dashboard period, for every period from 1 to 365 days.
  - **Statuses:** at least one open order in each of Placed, Accepted, Ready and PickedUp, an unassigned order, and delivered and rejected orders (behaviours 27–29).
  - **Delivered orders:** every one has all five status changes, and each step time lies within its range, with acceptance from 1 to 5 minutes (behaviour 30).
  - **Commission:** every delivered order's commission and service fee equal the commission calculation for its delivery, including at the restaurant with its own scale, and with a delivery from before the demo data that lifts a restaurant into the 20,000 DKK sales tier (behaviours 33 and 35).
  - **Sales tiers:** with only the default sales tier, the 20,000 DKK tier is added. With tiers an admin has set, the tiers are unchanged (behaviour 34).
  - **Users and data:** 25 customers, 8 delivery agents and 10 restaurant managers, feedback on some delivered orders, and the read state of status changes by age (behaviours 15–17, 36 and 37).
  - **Repeat runs:** a second run adds nothing and logs that the demo data is present (behaviour 7).
  - **Pre-existing user:** an existing user with a demo email is unchanged, and an existing user with another role in a demo delivery agent's place delivers no demo order (behaviour 19).
- **Demo data startup, HTTP, with the `demo` profile:**
  - **Logins:** a demo customer, delivery agent and restaurant manager each log in through `POST /v1/users/login`, and `GET /v1/users/me` reports their role; `demo-login` (behaviour 18).
  - **Dashboard scenario:** as admin, `GET /v1/admin/dashboard?days=365` has a value for every average time and more than 0 open orders in each open status. Orders per 24 hours times days rises from `days=1` to `days=7` to `days=365`. Prior art: `SeedInitializerTest`.
- **Profile exclusion:** with the default profile and every seed password set, startup seeds no demo restaurant and no order; prior art `SeedOrderConflictsDisabledTest` (behaviours 2 and 38).
- **Manual, prod guard:** `deploy.sh` checked with sample `backend.env` lines, as in #52.
  - A prod deployment is blocked by `SPRING_PROFILES_ACTIVE=demo` and `SPRING_PROFILES_ACTIVE=local,demo`.
  - It passes when the variable is empty, commented out or names another profile.
  - Stage is never blocked.
- **Manual, stage:** follow the _Demo data on stage_ guide on stage. The log line appears and reports a seeding time under 30 seconds, a demo customer logs in, and the admin dashboard shows the demo restaurants (behaviours 10 and 41). Seeding time isn't asserted in a test, because a test machine's speed says little about stage's.

## Out of scope

- Refreshing stage's demo data once it has aged. Proposed follow-up issue: "Refresh the demo data on stage".
- Real images for the demo menu items. Proposed follow-up issue in Kanban4sem/MTOGO-Frontend: "Add images for the demo menu items".
- Repairing demo data that someone has partly deleted.
- Demo data on prod.
- Changes to the API or the frontend.

## Further notes

Stage needs the demo data on 2026-12-02. The _Demo data on stage_ guide and the `deploy.sh` guard are part of this issue. The new `deploy.sh` must be installed on the droplet before prod is deployed again, or the profile guard doesn't apply.

## Implementation notes

<!-- Written by /mtogo-implement and /mtogo-review. -->

### Spec 1.0 - 2026-12-01 - #104

- **Built:** `DemoDataSeedService` in `mtogo.server`, a bean only in the `demo` profile, seeds the demo data in one transaction: the 8 new restaurants from `DemoCatalog` with their menus, the demo customers, delivery agents and restaurant managers through `UserSeedService.seed(seedPasswords, seededUsers)`, MTOGO Pizza's own scale through `CommissionService.saveRestaurantScale`, the 20,000 DKK sales tier through `CommissionService.replaceTiers` when the default tier is the only one, and the orders. `DemoCatalog` describes each new restaurant by its manager's email, popularity, `OrderHistory` (`ONGOING`, `NONE` or `ENDED`) and whether it has its own scale. The service skips everything and logs each missing variable when `SEED_CUSTOMER_PASSWORD` or `SEED_DELIVERY_AGENT_PASSWORD` is blank, leaves out the managers when `SEED_RESTAURANT_PASSWORD` is blank, seeds nothing when any demo restaurant name exists, and logs the number of orders and the seconds the seeding took. A user who already has a demo email with another role is left out of the demo orders. `DemoOrderGenerator` builds the orders as `Order` entities through `moveTo`, `assignDeliveryAgent`, `addLine` and `recordCommission`, with the order feature's `Clock`. The placement times draw from `SplittableRandom(104)`, and each order from its own seed, derived from its day and its place in that day, so the orders at either end of the 365 days don't change the others. Two orders a day around lunch and dinner plus extras that grow towards now are placed at least 90 minutes before now, so every delivered step lies in the past. One table of steps holds the time range of each step. The 10 newest orders are the open ones, about 5% of the others are rejected and the rest delivered. Each delivered order's commission comes from `CommissionService.calculate`, with the restaurant's sales in the 30 days before: the deliveries already in the database, from `OrderRepository.findDeliveredSalesSince` as `DeliveredSale`, and the generated deliveries. MTOGO Café took orders until 60 days before seeding, and `agent8@mtogo.example` delivers nothing from the start of the current month. `OrderBatchRepository` in the order feature inserts the orders, addresses, lines, status changes and feedback with `JdbcTemplate.batchUpdate`, taking the ids from the identity sequences. `SeededUser` moved out of `UserSeedService` so the demo users go through the same seeding, and `OrderFeedback` got a public constructor and getters for the generator and the batch insert. `UserSeedInitializer` is renamed `SeedInitializer`, because it now seeds both. `deploy.sh` refuses a prod deployment while prod's `backend.env` sets `SPRING_PROFILES_ACTIVE` to a list that contains `demo`. Documented in `docs/local-development.md` (_Demo data_), `docs/deployment.md` (_Demo data on stage_) and `deploy/backend.env.example`.
- **Deviations:** Spec 1.0 was corrected in place before it reached `main`. Behaviour 11 lists 8 new restaurants (Mexican added), and behaviour 17 says 10 restaurant managers, so the acceptance criterion of at least 10 restaurants holds. After the first review, behaviours 9, 19 and 35 and the testing decisions were sharpened. Seeding speed (behaviour 10) moved from a test to the manual stage check. `SeedInitializer` runs the demo seeding right after the seeded users through an `ObjectProvider`, instead of a second `SmartInitializingSingleton`, because Spring calls those in registration order and ignores `@Order`. A seed takes 12 to 16 seconds in this dev container, most of it the commission lookups (two queries per delivered order) and the batch round trips.
- **Tests:**
  - `DemoDataSeedServiceTest`, with a fixed clock:
    - `server/demo-data-seed-service/seed-passwords.csv`. `expected` is `ACCEPT`, or the seed passwords the log names as missing.
    - The repeat-run, leftover demo restaurant, existing user, user with another role, invalid password rollback and admin sales tier scenarios.
    - An earlier delivery that lifts MTOGO Kebab into the 20,000 DKK tier.
    - A `@TestFactory` that seeds once and checks, as dynamic tests: restaurants, orders over time, more orders in every longer period from 1 to 365 days, statuses, delivered step times, order lines, commission, sales tier, users, idle delivery agent, feedback and read state.
  - `SeedInitializerTest`:
    - Startup without the demo profile and with every seed password set, which seeds no demo data.
    - A nested class that starts a backend with the demo profile on its own database. It covers `server/seed-initializer/login-demo-users.csv` over `POST /v1/users/login` and `GET /v1/users/me`, and the admin dashboard for 1, 7 and 365 days.
  - Manual: the `deploy.sh` guard, checked with sample `backend.env` lines. `demo`, `local,demo`, `"demo, local"` and `demo # stage only` block prod. Empty, commented-out, `local` and `demonstration` pass, and stage is never blocked.
  - To run after delivery: the _Demo data on stage_ guide on stage, including the seeding time in the log (behaviours 10 and 41).
- **Follow-up:** None created. The spec's proposed follow-ups, "Refresh the demo data on stage" and "Add images for the demo menu items" in `MTOGO-Frontend`, wait for the developer's approval.

## Changelog

| Version | Date       | Change        | Issue |
| ------- | ---------- | ------------- | ----- |
| 1.0     | 2026-12-01 | First version | #104  |

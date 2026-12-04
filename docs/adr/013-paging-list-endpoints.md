# ADR-013: Paging List Endpoints

## Status

Accepted — [#107](https://github.com/Kanban4sem/MTOGO-Backend/issues/107)

## Context

The order lists returned every order an account ever had, and in #79's load test they grew throughout the run and were the slowest endpoints. No endpoint paged, so there was no convention for parameters, the response or limits. Spring's `Pageable` lets a client send any `sort` and serializing `PageImpl` exposes Spring's internal structure. Hibernate can't put a SQL limit on a query that fetches a collection: it loads every row, pages in memory and only logs HHH90003004. The frontend deploys after the backend, so a changed response shape must not break the frontend that is live.

## Decision

- A paged list endpoint takes explicit `@RequestParam`s, not `Pageable`: `page`, 1-based, at least 1, and `size`, from 1 to at most 50. A value outside these answers `400`. Filters are explicit parameters too. Clients can't choose the sort: each list has one fixed order, set in its query.
- The service converts `page` to Spring's 0-based `PageRequest`, which never reaches the API.
- The response is `PageDTO<T>`, with `items`, `page`, `size`, `totalItems` and `totalPages`. It lives in the feature that pages, and moves to shared code once a second feature pages, as coding standards rule 12 says. Spring's `Page` is never serialized. A page past the last one answers `200` with no items and the real totals.
- A list whose items need a collection fetches one page of ids with a count query first, then the items by those ids with their collection. `hibernate.query.fail_on_pagination_over_collection_fetch=true` makes a query that pages over a collection fetch fail instead of paging in memory.
- Turning an unpaged list into a paged one is an expand and contract on the same path. The paged handler answers requests with `page` (`@GetMapping(params = "page")`), and the old handler keeps answering requests without it, ignoring other paging and filter parameters. A follow-up issue, blocked by the frontend issue that moves to the paged list, removes the old handler and defaults `page` to 1.

## Alternatives

- **Spring's `Pageable` and `Page` in the API:** less code, but clients could sort by any property, `page` would be 0-based and the response would follow Spring's JSON.
- **Keyset (cursor) paging:** stable while new items arrive and fast deep in a list, but it can't jump to page N, which the frontend's page number in the address needs.
- **Returning open items plus the most recent finished ones:** keeps the response a list, but older items could no longer be reached.
- **A `/v2` path or a feature flag for the new shape:** both need more coordination than an opt-in parameter, and a `/v2` path needs its own CORS and security rules.

## Consequences

- Each paged request runs a count query besides the page itself.
- During an expand and contract, the unpaged path stays as slow as before until the follow-up issue removes it.
- A page can shift when items are added between two requests, so an item can appear on two pages or be skipped while paging.
- A future list that needs more than 50 items in one response must change this decision.

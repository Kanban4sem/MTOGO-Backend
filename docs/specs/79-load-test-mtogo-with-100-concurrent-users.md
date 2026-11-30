# Load test MTOGO with 100 concurrent users

**Version:** 1.0 · **Date:** 2026-11-30 · **Issue:** #79 · **Feature flag:** None

## Acceptance criteria

Copied from #79. The issue is the source: change the issue first, then this copy.

- [ ] The k6 script runs 100 concurrent virtual users against stage with the agreed scenario mix and load profile
- [ ] The script refuses any host other than stage, and in the smoke profile any host other than a local backend, before it sends a request
- [ ] The run stops on its own when the 5xx rate exceeds 5% or p95 exceeds 2 s, shown by a smoke run with a lowered limit
- [ ] A smoke run of the script against a local backend completes without failed checks
- [ ] A run starts only when the go/no-go check holds, and the result records its output
- [ ] The result states whether p95 measured on the server stayed under 500 ms and the 5xx rate measured by k6 stayed under 1% at 100 users, and also reports k6's p95
- [ ] The result records the run's start and end time in UTC, with Grafana screenshots of latency, 5xx rate, CPU and memory that don't show a login name
- [ ] Stage's database is restored to its state before the run, and the result says so with the row count of every table before and after
- [ ] The dump is deleted after a successful restore

## Behaviour

### Virtual users

1. The full profile ramps up in steps of 25 virtual users, 2 minutes each, to 100, holds 100 for 10 minutes and ramps down over 1 minute, about 17 minutes in all.
2. The smoke profile runs 1 virtual user against a local backend, to check the script before a real run.
3. Of every 100 virtual users, 70 browse anonymously, 20 are customers, 6 are restaurant managers and 4 are delivery agents.
4. A browsing virtual user lists the restaurants and opens a restaurant's menus.
5. A customer virtual user places orders and polls its orders.
6. A restaurant manager virtual user accepts Placed orders and marks Accepted orders Ready, and rejects about 1 in 10 Placed orders.
7. A delivery agent virtual user takes an unassigned order, picks it up and delivers it.
8. Every virtual user waits 1–3 seconds at random between requests.
9. The virtual users share the four seeded accounts (ADR-006): `customer@`, `kebab@`, `bakery@` and `agent@mtogo.example`. Each virtual user logs in once and logs in again when its token expires after 15 minutes. No account is created.
10. A 409 when two virtual users race for the same order counts as expected, not as a failure.
11. Both profiles refuse to start, before they send any request, when `SEED_CUSTOMER_PASSWORD`, `SEED_RESTAURANT_PASSWORD` or `SEED_DELIVERY_AGENT_PASSWORD` is empty, and name the empty ones.

### Refusing a host

1. The script refuses to start without a `BASE_URL`.
2. The full profile accepts only `https://stage.mtogo.saldic.dev`, and refuses prod and every other host.
3. The smoke profile accepts only the local backend at `http://host.docker.internal:8080`, and refuses stage, so a smoke run never leaves test orders on stage.
4. A host is accepted only when the normalised URL is exactly equal to an accepted one. `https://stage.mtogo.saldic.dev.example.com` is refused.
5. A refused host stops the script before it sends any request.

### Stopping early

1. A run stops on its own when the 5xx rate is above 5%, or when p95 is above 2000 ms. Neither limit is checked during the first minute.
2. The 5xx rate counts 5xx responses and requests that got no response, a timeout or connection error. A 409 or another 4xx doesn't count.
3. The smoke profile reads both limits from environment variables, so a smoke run can show that the abort works. The full profile always uses 5% and 2000 ms and doesn't read the variables.
4. The script prints the limits it runs with.
5. The pass/fail targets (p95 under 500 ms, 5xx rate under 1%) are reported but never stop a run.
6. The person running the test stops k6 by hand when the droplet's available memory in Grafana drops below 128 MiB or any container restarts, which protects prod.

### The window on the droplet

1. A window script on the droplet runs the window once the go/no-go check holds: snapshot, waiting for the run, restore and checks.
2. The window script is started in a tmux session. After a dropped SSH connection, it keeps running, and the person logs in again and runs `tmux attach`. The script doesn't check for tmux.
3. The window script writes everything it prints to a log file as well, named after the window's UTC timestamp and readable only by `deploy`, and prints the log's path at the start. The tmux session closes when the script exits, so the log is what remains of the end time, the row counts and the manual-restore message. The log is kept after the window.
4. The window script prints its own sha256 at the start, so a run can be matched to the installed copy.
5. The window script holds the deploy lock for the whole window. A stage or prod deployment that arrives during the window waits, or fails if its SSH connection drops, and is re-run after the window.
6. The window script only acts on stage. It stops unless the database container belongs to the `stage` compose project. It checks this before the dump and again right before it drops the database.
7. Before the run, the window script stops stage's backend, counts the rows of every table and dumps stage's database, so the counts and the dump come from the same idle database. It checks that the dump can be read, starts the backend again and prints the row counts, the backend tag and the start time in UTC. Stage is down for about a minute.
8. The dump is readable only by `deploy`, in a folder only `deploy` can open.
9. The window script waits until the person types `restore` once k6 has finished or stopped.
10. The restore stops stage's backend, drops and recreates stage's database, restores the dump and starts the backend again. Stage is down for about a minute, so about 2 minutes in all with the snapshot.
11. After the restore, the window script checks that stage answers 200 on `/v1/features` and that the row count of every table matches the count from before the run. It then deletes the dump and prints the end time in UTC.
12. When the window script stops during the snapshot, stage's database is unchanged. The script deletes the unfinished dump and starts stage's backend again.
13. When the window script stops after the snapshot and before the restore starts, on an error, Ctrl-C, `TERM` or `HUP` (the tmux session being killed), stage's backend keeps running. The dump is kept, and the script prints how to restore by hand.
14. When the window script stops during the restore, stage's backend stays stopped, the dump is kept, and the script prints how to finish the restore by hand.

### Go/no-go check

1. Before the window script starts, the person running the window works through the go/no-go checklist in the load-testing guide on the droplet. The window doesn't start unless all of these hold:
   - at least 256 MiB available on the droplet (`free -m`)
   - no container has been OOM-killed, and every container has `RestartCount` 0 (`docker inspect`). A deployment creates a new container that starts at 0, so a higher count means Docker restarted a crashed container. Nothing is stored between windows.
   - stage and prod answer 200 on `/v1/features` (`curl`)
2. The checklist's output is pasted into the result, whether the window starts or not.

### Instructions

1. The instructions say that the window is announced to the team, with no merges to `main` and no releases during it, because the restore removes anything else done on stage in the window.
2. The instructions say that running the window needs an SSH login on the droplet with `sudo` (#63).
3. The instructions give the window script's start as one line to copy, which starts it in tmux: `tmux new -s loadtest 'sudo -u deploy /opt/mtogo/load-test/stage-window.sh'`. After a dropped connection, `tmux attach -t loadtest` gets back to it.
4. The instructions have a manual restore, with the same commands the window script runs and prints, that works without the window script's output on screen, for a `kill -9` or a reboot that skip the script's clean-up: read the window's log, find the kept dump, stop stage's backend, drop and recreate the database, restore the dump, start the backend, and check the row counts and `/v1/features`.
5. The instructions warn that the deploy lock is released when the window script dies. A deployment that then runs starts stage's backend on an empty database, where Flyway creates a fresh schema and seeding creates the seeded users. The manual restore still works, because it drops the database first.
6. The instructions have the person running k6 enter each seeded password with `read -rs`, export it, pass it to Docker by name only, and unset all three after the run. No password appears in the shell history or on a command line.
7. The instructions say what to do when the go/no-go check finds a container with a `RestartCount` above 0: find out why it restarted with `docker logs` and `OOMKilled`, then recreate it with `docker compose up -d --force-recreate <service>` at a quiet time. For prod's database this means a short prod outage.
8. The instructions have the person warm up stage's backend before k6 starts, because the window script restarts it right before `Start k6 now` and k6's p95 over the whole run so far can trip the abort on a cold backend. They wait 2–3 minutes after `Start k6 now` and call `/v1/restaurants` a few times with `curl`. If k6 still aborts at about 1 minute, they run it again, because the window script keeps waiting for `restore`.

### The result

1. Each run gets its own section in the load-testing guide, including a run that was stopped early or never started.
2. The result records:
   - the start and end times in UTC
   - stage's backend tag
   - the k6 image version
   - the window script's sha256 and the repository's commit SHA it was installed from
   - the go/no-go checklist's output
   - the abort limits used
   - the step reached, or where the run stopped
3. The result judges the 500 ms target on the p95 measured on the server: the highest 5-minute p95 for stage whose whole window lies within the 10-minute hold at 100 users. It records the exact PromQL query, so later runs are judged the same way.
4. The result judges the 1% target on the 5xx rate measured by k6, which also counts the 502 and 504 responses Caddy gives when the backend doesn't answer, and requests that got no response.
5. The result also reports k6's p95, taken from k6's summary file.
6. The result reports the peak CPU and memory of the containers and the host, and the host's swap in use before, at its peak and after the run.
7. The result reports the row count of every table before the run and after the restore, copied from the window's log, and says whether stage was restored.
8. The result notes that stage's backend has a memory limit but no CPU limit, so during the run it can use the whole droplet's CPU and slow prod and Prometheus.
9. The result has Grafana screenshots of latency, 5xx rate, CPU and memory, cropped so that no login name shows, and a Grafana link to the run's time range.
10. When the targets don't hold, the result says where the system broke, and each bottleneck becomes a follow-up issue that the result links.

## Implementation decisions

- **ADRs:** none new. ADR-006 (seeded users and their passwords from `SEED_CUSTOMER_PASSWORD`, `SEED_RESTAURANT_PASSWORD` and `SEED_DELIVERY_AGENT_PASSWORD`), ADR-003, ADR-007 and ADR-008 apply unchanged. Prod having no seeded users is a second guard behind the host check.
- **Option B:** chosen on 2026-11-30 by the DevOps & Flow Lead. The test runs against stage, and stage's database is snapshotted and restored around the run. Option A (keeping the test data) was rejected:
  - Test orders would stay in stage's database for good.
  - They would keep `mtogo_orders_unassigned` raised.
  - They would skew the admin dashboard, the rejection share and `agent@`'s delivery bonuses.
  - Two runs couldn't be compared.
  - Deleting the test orders one by one isn't safe, because the seeded users are shared with manual testing.

  Option C (a local environment) and option D (a cloned droplet) were considered too.

- **The k6 script:**
  - It lives in `load-test/` and runs with k6 from a pinned `grafana/k6` image on a developer's machine, never on the droplet, so the load generator doesn't compete with the system under test.
  - Nothing is added to the dev container, `./mvnw verify`, the pre-commit hook or CI.
  - The profile is chosen with `PROFILE` (`full` or `smoke`) and the host with `BASE_URL`, which has no default.
  - The host check runs in k6's init code, as an exact match on the normalised URL.
  - The smoke run's Docker command has two forms. On Docker Desktop (Mac and Windows) it has no `--add-host`, because Docker Desktop's own `host.docker.internal` reaches the local backend and `--add-host` would replace it with an address the backend doesn't answer on. On Linux it adds `--add-host=host.docker.internal:host-gateway`.
  - The scenarios use the existing `/v1` endpoints for restaurants and menus, login, placing orders, customer orders, restaurant orders and delivery-agent orders. The API doesn't change.
- **Thresholds:**
  - **Abort thresholds:** `abortOnFail` with `delayAbortEval` of 1 minute, at a 5xx rate above 5% and a p95 above 2000 ms.
  - **5xx rate:** measured with a custom rate metric over 5xx responses and status 0 (a timeout or connection error), because `http_req_failed` also counts the expected 409s.
  - **Checks:** no threshold. Failed checks are reported in the summary, and the exit code shows only an abort or a missed target.
  - **Setting the limits:** only the smoke profile reads the abort limits from environment variables. The full profile has 5% and 2000 ms fixed.
  - **Reported targets:** 500 ms and 1% are reported without aborting.
  - **Calculation:** k6 calculates thresholds over the whole run so far, which is why the manual stop on memory and restarts is kept.
- **Summary file:** k6 writes its end-of-test summary to a JSON file in a folder under `load-test/` that is in `.gitignore`. The result's numbers come from it, and the file itself isn't committed.
- **The window script:**
  - **Where it lives:** in `load-test/`. It is installed on the droplet by hand like the monitoring stack: copied to the admin's home directory, then `install`ed into `/opt/mtogo/load-test/` owned by `deploy` with mode 700, and run with `sudo -u deploy` in a tmux session started by the same command.
  - **Stage only:** the stage path is a read-only constant. Every `docker compose` call uses `--project-directory /opt/mtogo/stage`, never `cd`. Nothing can override the path.
  - **Shell settings:** it runs with `set -euo pipefail`.
  - **Log:** with `umask 077`, everything the script prints, the trap's messages included, also goes to `/opt/mtogo/load-test/stage-<UTC timestamp>.log`, with the same timestamp as the dump. The log is mode 600 and kept after the window.
  - **Deploy lock:** it holds `flock` on `/opt/mtogo/deploy.lock`, the lock `deploy.sh` takes. The lock is a safety net, not the plan. The plan is the announced window.
  - **Guard:** it finds the database container through the stage project. It prints the container's name and its `com.docker.compose.project` label, and stops unless the label is `stage` and the name starts with `stage-`.
  - **Dump:** `pg_dump` in custom format with `umask 077`, to `/opt/mtogo/load-test/stage-<UTC timestamp>.dump`, checked with `pg_restore --list`.
  - **Row counts:** every table in the `public` schema, with stage's backend stopped right before the dump, and after the restore.
  - **Restore:**
    - Stop the backend.
    - `DROP DATABASE mtogo WITH (FORCE)` and `CREATE DATABASE mtogo OWNER mtogo`, run against the `postgres` database.
    - `pg_restore --exit-on-error`.
    - `docker compose up -d --wait backend`.

    Dropping and recreating the database gives exactly the state before the run, unlike `--clean`, which only removes objects that are in the dump.

  - **Trap:** on `EXIT`, `INT`, `TERM` and `HUP`, with a clean-up and message that depend on the step reached.
- **The load-testing guide:** `docs/load-testing.md` contains:
  - the instructions for the smoke run and the full run
  - the passwords handled with `read -rs`
  - announcing the window
  - the go/no-go checklist and what to do about a container with a `RestartCount` above 0
  - installing the window script, the one-line tmux command to start it, and `tmux attach` after a dropped connection
  - the manual restore, starting from the window's log
  - the warning about the lock being released
  - a section for each run's result

  Screenshots go in `docs/load-testing/`.

- **API contract:** no change. The frontend is not affected.

## Testing decisions

The issue adds a k6 script, a shell script and documentation, but changes no Java code, so there are no JUnit tests, CSV rule sets or CI changes. The checks are run by hand and recorded in the implementation note.

- **Host guard**, a decision table of profile × host. Only full with stage and smoke with the local backend are accepted. Each refusal exits non-zero with 0 HTTP requests in the summary:
  - full with `https://mtogo.saldic.dev` → refused
  - smoke with `https://stage.mtogo.saldic.dev` → refused
  - no `BASE_URL` → refused
  - full with `https://stage.mtogo.saldic.dev.example.com` → refused
- **Abort limits:**
  - A smoke run with an impossible p95 limit, such as 1 ms, stops on its own with k6's threshold exit code (99) and prints the lowered limit.
- **Smoke run:** 1 virtual user against the local backend completes with no failed checks, and covers browsing, placing an order, a restaurant manager moving it on and a delivery agent delivering it.
- **Window script:**
  - `shellcheck` from the `koalaman/shellcheck` image passes. It isn't added to the pre-commit hook.
  - The guard is reviewed against the decisions above. Its printed output from the first window is recorded.
  - In the first window, the log exists with mode 600 and holds everything the script printed. Its path and mode are recorded.
  - The first real window is the restore's test: the row count of every table matches before and after, and `/v1/features` answers 200. If not, the dump is kept.
- **Go/no-go and the result:** the pasted go/no-go checklist output and the run's result section are checked against the acceptance criteria and the result's behaviours above, screenshots included.

## Out of scope

- Tuning or fixing a bottleneck the run finds. Each becomes a follow-up issue.
- A run in CI, on a schedule or from the droplet.
- A local environment with the droplet's limits (option C) or a cloned droplet (option D).
- Feature flag, ADR, glossary term, API change or frontend issue.
- Backups of prod's database: #105.
- A CPU limit for the backends. An issue is created only if the result shows that prod or Prometheus slowed down.

## Further notes

No feature flag: the backend doesn't change, and the load test and the window script only run when someone starts them.

From #78's measurement 24 hours after setup:

- 849 MiB was available, and no container was OOM-killed or restarted.
- Stage's backend used 336 MiB of its 768 MiB limit, so it can grow by about 430 MiB. Stage's database has no memory limit, so available memory may fall to about 300–400 MiB at 100 users.
- 307 MiB of swap was already in use, so memory pressure may show up as rising latency from swapping before any OOM kill.

Prometheus keeps metrics for 7 days, so the screenshots and the recorded start and end times are what remain of a run afterwards.

## Implementation notes

<!-- Written by /mtogo-implement and /mtogo-review. -->

### Spec 1.0 - 2026-11-30 - #79

- **Built:**
  - The k6 script with the full and the smoke profile, run from `grafana/k6:1.4.2`. The abort limits in the smoke profile come from `ABORT_SERVER_ERROR_RATE` and `ABORT_P95_MS`. The 5xx rate counts status 0 as well, and there is no threshold on checks. The seeded restaurants and their managers are one map, and the restaurant-manager scenario's iterations take turns between the two restaurants.
  - The password check, after run 1 of the first window tested only browsing. Both profiles refuse to start when a seed password is empty, with exit code 107 like a refused host.
  - The window script, installed by hand on the droplet. It stops stage's backend for the row counts and the dump, and starts it again before k6 runs. Every database command goes through `docker compose` with `-f compose.yml`, and the manual restore it prints is the same commands as its restore and the guide's.
  - The load-testing guide with the smoke and full run, passwords, go/no-go check, installing and starting the window, the manual restore, the warm-up before k6, the lock warning, the PromQL queries and what a result records. The smoke command has a Docker Desktop form without `--add-host` and a Linux form with it. It is linked from the README. `load-test/results/` is in `.gitignore`.
- **Deviations:**
  - A refused host stops k6 in its init code with exit code 107, before the test starts. k6 prints no summary then, so "0 HTTP requests in the summary" shows as no summary at all.
  - The script also refuses a missing or unknown `PROFILE`.
  - The smoke profile repeats its journey for 2 minutes, so a lowered limit can abort it after the first minute.
  - The restaurant managers are split between the two restaurants per iteration, not per virtual user, because k6 numbers virtual users across all scenarios.
  - When the window script stops during the restore, its trap stops stage's backend itself. Bash runs the trap only after the running command, which may already have started the backend again.
- **Tests:** all run by hand on 2026-11-30, against the scripts as fixed in the first review round, unless a line says otherwise. The backend was the image `7ba2452`, run from `deploy/compose.yml` as compose project `stage` with throwaway secrets. k6 ran on the project's network, with `host.docker.internal` mapped to the backend container.
  - **Host guard:** before the fixes, full with prod, smoke with stage, no `BASE_URL`, and full with `https://stage.mtogo.saldic.dev.example.com` each exited with code 107 before any request, and full with `HTTPS://Stage.mtogo.saldic.dev/` was accepted. After the fixes, full with prod still exits with code 107. `k6 inspect` shows 17m30s with the graceful stop, 100 users at most, limits of 5% and 2000 ms with the 1% and 500 ms targets, and no threshold on checks.
  - **Smoke run:** exit code 0, with 79 of 79 checks passing over 5 iterations, a p95 of 166 ms and no 5xx responses. Every iteration's order went Placed → Accepted → Ready → taken → Picked up → Delivered, and "smoke: restaurant manager found" passed each time. A first attempt right after the backend's first start passed all 15 of its checks, but aborted on p95 (15.76 s) as the backend warmed up. An attempt through the host's `host.docker.internal`, which resolves to IPv6 here, timed out after 60 s. That status 0 counted as a server error and aborted the run, as the 5xx rate now intends.
  - **Abort:** with `ABORT_P95_MS=1`, the script printed the 1 ms limit and stopped on its own at 1m02s with exit code 99.
  - **Roles:** the four full-profile roles ran together for 90 s through a throwaway wrapper over the smoke profile (3 browsing, 3 customers, 2 restaurant managers, 2 delivery agents). Exit code 0, 452 of 452 checks passed, no 5xx responses and a p95 of 92 ms. Both restaurants' orders were accepted and marked Ready, and orders reached every status, Rejected included.
  - **Window script:** `koalaman/shellcheck:v0.11.0` passes.
  - **Window rehearsal:** the window script ran in a `docker:27-cli` container standing in for the droplet, as `deploy`, against `/opt/mtogo/stage` as compose project `stage`. Its only change was `STAGE_URL`, pointed at the local backend:
    - **Snapshot:** stage's backend stopped before the row counts and the dump, and was healthy again before "Start k6 now". The snapshot took 28 s.
    - **`TERM` during the snapshot,** with the backend stopped: the script deleted the unfinished dump, started the backend again (healthy) and exited with 143.
    - **Restore:** a smoke run and a new table during the window were removed. The row count of all 16 tables matched, `/v1/features` answered 200 and the dump was deleted. The restore took 29 s.
    - **Log:** every window's log is mode 600 in a mode 700 folder, and is byte for byte what the script printed.
    - **`HUP` while waiting:** the backend kept running and the dump was kept. The printed manual restore is the same as the guide's commands. Running it restored stage, and the guide's row-count check matched the log.
    - **From before the fixes:** `TERM` during the restore left the backend stopped and kept the dump. A compose project other than `stage` stopped the script before the dump.
  - **First real window,** 2026-11-30 from 20:57:46Z to 21:43:31Z, with the window script from `7f9e4a6` against stage's backend `7ba2452`. The go/no-go check held. Run 1 tested only browsing, because the passwords were set in another terminal and every login failed. Run 2 stopped on its own on k6's p95 6m44s into the hold at 100 users, with p95 on the server at 3.58 s and no 5xx responses: the 500 ms target was not met. Stage was restored with matching row counts and the dump was deleted. The result is in `docs/load-testing.md`.
  - **Password check:** `k6 inspect` with the variables passed to k6. With none set, with `SEED_CUSTOMER_PASSWORD` empty, and in the smoke profile with `SEED_DELIVERY_AGENT_PASSWORD` missing, the script exited with code 107 and named the empty ones. With all three set, both profiles were accepted. Prod is still refused by the host check first.
- **Follow-up:** #106 loads the order lists without a query per order, and #107 limits the order lists' length.

## Changelog

| Version | Date       | Change        | Issue |
| ------- | ---------- | ------------- | ----- |
| 1.0     | 2026-11-30 | First version | #79   |

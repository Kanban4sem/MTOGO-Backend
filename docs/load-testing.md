# Load Testing

How to check that MTOGO handles 100 concurrent users, and the result of each run. The decisions behind the test are in the [spec](specs/79-load-test-mtogo-with-100-concurrent-users.md).

The test has two parts in `load-test/`:

- **`mtogo.js`**, a k6 script you run with Docker from your own machine, never from the droplet, so the load generator doesn't compete with the system it measures.
- **`stage-window.sh`**, the window script on the droplet. It holds deployments back, snapshots stage's database before the run and restores it afterwards.

Stage and prod share one droplet, so a run also loads prod. Stage's backend has a memory limit but no CPU limit, so during the run it can use the whole droplet's CPU and slow prod and Prometheus.

## The k6 script

The script needs two variables and has no defaults:

- `PROFILE`: `full` runs 100 virtual users against stage. `smoke` runs 1 virtual user against a backend on your own machine, to check the script before a real run.
- `BASE_URL`: `full` accepts only `https://stage.mtogo.saldic.dev` and `smoke` accepts only `http://host.docker.internal:8080`. Any other host, prod included, stops the script before it sends a request.

**Full profile.** Steps of 25 virtual users, 2 minutes each, then 10 minutes at 100 and 1 minute down, about 17 minutes in all. Of every 100 users, 70 browse restaurants and menus, 20 are customers who place orders and poll them, 6 are restaurant managers who accept, reject about 1 in 10 and mark orders Ready, and 4 are delivery agents who take, pick up and deliver orders. Every user waits 1–3 seconds between requests. They share the seeded users `customer@`, `kebab@`, `bakery@` and `agent@mtogo.example` ([ADR-006](adr/006-seeded-user-credentials.md)), and a 409 when two of them race for the same order counts as expected.

**Smoke profile.** For 2 minutes, 1 virtual user browses, places an order, accepts it and marks it Ready as its restaurant manager, and takes, picks up and delivers it as the delivery agent. Every check must pass.

**Stopping early.** The run stops on its own when more than 5% of the requests fail on the server or p95 is above 2000 ms. A request fails on the server when it gets a 5xx or no response at all: a timeout or connection error, which k6 reports as status 0. A 409 or another 4xx doesn't count. Neither limit is checked during the first minute, and k6 calculates both over the whole run so far. The full profile always uses these limits. The smoke profile reads `ABORT_SERVER_ERROR_RATE` and `ABORT_P95_MS`, so a smoke run can show that the abort works. The targets, p95 under 500 ms and a 5xx rate under 1%, are reported but never stop a run. The script prints the limits it runs with.

**Stopping by hand.** Watch Grafana during the run and stop k6 with Ctrl-C when the droplet's available memory drops below 128 MiB or any container restarts. That protects prod.

### Passwords

The seeded passwords are in stage's `backend.env`, or locally in your `.env`. Enter each one without echo, so it never appears in your shell history or on a command line. In the terminal on your own machine:

```bash
printf 'Customer password: '; read -rs SEED_CUSTOMER_PASSWORD; echo
printf 'Restaurant password: '; read -rs SEED_RESTAURANT_PASSWORD; echo
printf 'Delivery agent password: '; read -rs SEED_DELIVERY_AGENT_PASSWORD; echo
export SEED_CUSTOMER_PASSWORD SEED_RESTAURANT_PASSWORD SEED_DELIVERY_AGENT_PASSWORD
```

The `docker run` commands below pass them by name only, so enter them in the terminal that runs k6. The script refuses to start when any of them is empty. After the run, remove them:

```bash
unset SEED_CUSTOMER_PASSWORD SEED_RESTAURANT_PASSWORD SEED_DELIVERY_AGENT_PASSWORD
```

### Smoke run

Run it before every full run. Start the backend on your own machine on port 8080 with the three seed passwords set, as described in [Local development](local-development.md). Then, on your own machine outside the dev container, from the repository root.

On Docker Desktop (Mac and Windows), where `host.docker.internal` already reaches your machine:

```bash
mkdir -p load-test/results
docker run --rm \
  -u "$(id -u):$(id -g)" -v "$PWD/load-test:/scripts" \
  -e PROFILE=smoke -e BASE_URL=http://host.docker.internal:8080 \
  -e SEED_CUSTOMER_PASSWORD -e SEED_RESTAURANT_PASSWORD -e SEED_DELIVERY_AGENT_PASSWORD \
  grafana/k6:1.4.2 run --summary-export=/scripts/results/smoke.json /scripts/mtogo.js
```

On Linux, where Docker has no `host.docker.internal` of its own, add `--add-host`:

```bash
mkdir -p load-test/results
docker run --rm --add-host=host.docker.internal:host-gateway \
  -u "$(id -u):$(id -g)" -v "$PWD/load-test:/scripts" \
  -e PROFILE=smoke -e BASE_URL=http://host.docker.internal:8080 \
  -e SEED_CUSTOMER_PASSWORD -e SEED_RESTAURANT_PASSWORD -e SEED_DELIVERY_AGENT_PASSWORD \
  grafana/k6:1.4.2 run --summary-export=/scripts/results/smoke.json /scripts/mtogo.js
```

Don't add `--add-host` on Docker Desktop: it replaces Docker Desktop's own `host.docker.internal` with an address the backend doesn't answer on, and every request times out.

Run the local backend without `ADDRESS_REGISTER_API_KEY`. With a key, every order the smoke run places checks its address against the address register and spends that key's quota, as described in [Address register](local-development.md#address-register).

It must end with exit code 0 and `checks_failed: 0.00%`. A failed check doesn't change the exit code, so read the summary. To check that the abort works, add `-e ABORT_P95_MS=1`: the run must stop on its own after 1 minute with exit code 99.

`load-test/results/` is in `.gitignore`.

## Install the window script

Install it again whenever `load-test/stage-window.sh` changes. On your own machine, from the repository root, note the commit SHA it comes from and copy it to your home directory on the droplet:

```bash
git rev-parse HEAD
scp load-test/stage-window.sh <you>@<droplet>:~/
```

On the droplet, put it in a folder only `deploy` can open, and remove your copy:

```bash
sudo install -d -o deploy -g deploy -m 700 /opt/mtogo/load-test
sudo install -o deploy -g deploy -m 700 ~/stage-window.sh /opt/mtogo/load-test/stage-window.sh
rm ~/stage-window.sh
sudo sha256sum /opt/mtogo/load-test/stage-window.sh
```

The window script prints its own sha256 when it starts, so a run can be matched to this copy. Running it needs an SSH login on the droplet with `sudo` (#63), and `tmux` (`sudo apt install tmux` if `tmux -V` fails).

## A window

The window is the time between the snapshot and the restore. The restore removes everything done on stage during the window. Stage is down twice, for about a minute each time, mostly while its backend starts again: during the snapshot, so the row counts and the dump come from the same idle database, and during the restore. That is about 2 minutes in all.

1. **Announce the window** to the team: when it starts, that nobody merges to `main` or releases during it, and that anything done on stage meanwhile is lost.

2. **Go/no-go check.** On the droplet, run:

   ```bash
   free -m
   sudo -u deploy docker inspect -f '{{.Name}} OOMKilled={{.State.OOMKilled}} RestartCount={{.RestartCount}}' $(sudo -u deploy docker ps -aq)
   curl -s -o /dev/null -w 'stage %{http_code}\n' https://stage.mtogo.saldic.dev/v1/features
   curl -s -o /dev/null -w 'prod %{http_code}\n' https://mtogo.saldic.dev/v1/features
   ```

   The window starts only when all of these hold:
   - at least 256 MiB in the `available` column of `free -m`
   - every container shows `OOMKilled=false RestartCount=0`. A deployment creates a new container that starts at 0, so a higher count means Docker restarted a crashed container.
   - stage and prod answer `200`

   Paste the output into the run's result, whether the window starts or not.

   **A container with a `RestartCount` above 0.** Find out why it restarted with `sudo -u deploy docker logs <container>` and its `OOMKilled`. Then, at a quiet time and in the container's own directory under `/opt/mtogo`, recreate it with `sudo -u deploy docker compose up -d --force-recreate <service>`, which sets the count back to 0. For prod's database this means a short prod outage. Run the go/no-go check again afterwards.

3. **Start the window script** in tmux, with this one line:

   ```bash
   tmux new -s loadtest 'sudo -u deploy /opt/mtogo/load-test/stage-window.sh'
   ```

   It prints the path of its log and its sha256, and takes the deploy lock. It then prints the database container it found, which must be `stage-db-1` in compose project `stage`, and the backend tag. It stops stage's backend, counts the rows of every table, dumps stage's database, checks the dump and starts the backend again without the address register key, so the load test never calls the register. It stops unless the backend has logged `Address register check is off`. Finally it prints the row counts and the start time. The restore starts the backend with the key again. A deployment that arrives during the window waits for the lock, or fails if its SSH connection drops, and is re-run after the window.

   When your SSH connection drops, the script keeps running. Log in again and get back to it with `tmux attach -t loadtest`.

4. **Warm up stage's backend.** The window script starts stage's backend again right before `Start k6 now`, and a cold backend answers slowly at first. k6 calculates p95 over the whole run so far, so slow first requests can trip the 2000 ms abort. Wait 2–3 minutes after `Start k6 now`, then call `/v1/restaurants` a few times from your own machine:

   ```bash
   for i in 1 2 3 4 5; do curl -s -o /dev/null -w '%{http_code} %{time_total}s\n' https://stage.mtogo.saldic.dev/v1/restaurants; done
   ```

   Start k6 when the calls answer `200` in well under a second.

5. **Run k6** on your own machine, with the passwords entered as above:

   ```bash
   mkdir -p load-test/results
   date -u +%FT%TZ
   docker run --rm --add-host=host.docker.internal:host-gateway \
     -u "$(id -u):$(id -g)" -v "$PWD/load-test:/scripts" \
     -e PROFILE=full -e BASE_URL=https://stage.mtogo.saldic.dev \
     -e SEED_CUSTOMER_PASSWORD -e SEED_RESTAURANT_PASSWORD -e SEED_DELIVERY_AGENT_PASSWORD \
     grafana/k6:1.4.2 run --summary-export=/scripts/results/full-<UTC timestamp>.json /scripts/mtogo.js
   date -u +%FT%TZ
   ```

   The two `date` lines are the run's start and end time. Watch Grafana and stop k6 by hand as described in [Stopping by hand](#the-k6-script). Unset the passwords afterwards.

   If k6 still aborts at about 1 minute on p95, run it again: the window script keeps waiting for `restore`. Record both runs in the result.

6. **Restore.** Type `restore` in the window script once k6 has finished or stopped. It stops stage's backend, drops and recreates stage's database, restores the dump and starts the backend again. It then checks that the row count of every table matches the count from before the run and that stage answers 200 on `/v1/features`, deletes the dump and prints the end time. The tmux session closes when the script exits.

7. **Write the result** as described in [Results](#results). The window's log in `/opt/mtogo/load-test/` has the start and end times and the row counts: read it with `sudo cat /opt/mtogo/load-test/stage-<UTC timestamp>.log`. The log is kept after the window.

### When the window script stops early

The script tells you what it left behind. Its last lines are also in the log.

- **During the snapshot**, or when the backend didn't log that the address register check is off: stage's database is unchanged. The script deletes the unfinished dump and starts stage's backend again, with its key. If that fails, start it with the last command of the manual restore. Check that `ADDRESS_REGISTER_API_KEY=''` still empties the key, for example that stage's `compose.yml` passes it as described in [Address register key](deployment.md#address-register-key), before you try again.
- **Before the restore** (an error, Ctrl-C, or `tmux kill-session`): stage's backend keeps running with the test data and without the address register key, and the dump is kept. Restore by hand, which starts the backend with the key again.
- **During the restore:** stage's backend stays stopped and the dump is kept. Finish the restore by hand.
- **After the restore, when a check fails:** the dump is kept. Compare the row counts in the log and restore by hand if they differ.

### Manual restore

This works without the window script's output on screen, for example after a `kill -9` or a reboot that skips the script's clean-up. On the droplet:

1. Find the window's log and its dump. Both are named after the window's UTC timestamp.

   ```bash
   sudo ls -l /opt/mtogo/load-test/
   sudo cat /opt/mtogo/load-test/stage-<UTC timestamp>.log
   ```

2. Stop stage's backend, drop and recreate the database and restore the dump. These are the commands the window script runs and prints:

   ```bash
   sudo -u deploy docker compose --project-directory /opt/mtogo/stage -f /opt/mtogo/stage/compose.yml stop backend
   sudo -u deploy docker compose --project-directory /opt/mtogo/stage -f /opt/mtogo/stage/compose.yml exec -T db psql -U mtogo -d postgres -v ON_ERROR_STOP=1 -c 'DROP DATABASE mtogo WITH (FORCE)' -c 'CREATE DATABASE mtogo OWNER mtogo'
   sudo -u deploy sh -c 'docker compose --project-directory /opt/mtogo/stage -f /opt/mtogo/stage/compose.yml exec -T db pg_restore -U mtogo -d mtogo --exit-on-error < /opt/mtogo/load-test/stage-<UTC timestamp>.dump'
   sudo -u deploy docker compose --project-directory /opt/mtogo/stage -f /opt/mtogo/stage/compose.yml up -d --wait --wait-timeout 180 backend
   ```

3. Check that the row counts match `Row counts before the run` in the log, and that stage answers 200:

   ```bash
   sudo -u deploy docker compose --project-directory /opt/mtogo/stage -f /opt/mtogo/stage/compose.yml exec -T db psql -U mtogo -d mtogo -v ON_ERROR_STOP=1 -tA -c "SELECT table_name || '|' || (xpath('/row/c/text()', query_to_xml(format('SELECT count(*) AS c FROM public.%I', table_name), false, true, '')))[1]::text FROM information_schema.tables WHERE table_schema = 'public' AND table_type = 'BASE TABLE' ORDER BY table_name"
   curl -s -o /dev/null -w '%{http_code}\n' https://stage.mtogo.saldic.dev/v1/features
   ```

4. Delete the dump: `sudo rm /opt/mtogo/load-test/stage-<UTC timestamp>.dump`.

**The deploy lock is released when the window script dies.** A stage deployment that then runs starts stage's backend on an empty database when the database was dropped, and Flyway creates a fresh schema and seeding creates the seeded users. The manual restore still works, because it drops the database first.

## Results

Each run gets its own section below, including a run that was stopped early or never started. Prometheus keeps metrics for 7 days, so take the numbers and screenshots within a week.

### Queries

Run them on the droplet, with `--time` set to the time named:

```bash
sudo -u deploy docker compose --project-directory /opt/mtogo/monitoring exec prometheus \
  promtool query instant --time <RFC 3339 time> http://localhost:9090 '<query>'
```

**p95 on the server**, judged against 500 ms: the highest 5-minute p95 for stage whose whole window lies within the 10-minute hold at 100 users. The hold runs from 6 to 16 minutes after k6 started, so run this at k6's start time plus 16 minutes.

```promql
max_over_time((histogram_quantile(0.95, sum by (le) (rate(http_server_requests_seconds_bucket{job="backend", env="stage", uri=~"/v1/.*"}[5m]))))[4m30s:30s])
```

When k6 stopped during the hold, run it at the stop time with the range set to the hold's length so far minus 5 minutes, such as `[1m44s:15s]` after 6m44s of hold. A value above 500 ms fails the target, because the full hold's highest p95 can only be higher. A value under 500 ms, or a stop less than 5 minutes into the hold, can't judge it. Add `method, uri` to `sum by (le)` for the p95 of each endpoint.

The backend's latency buckets end at 25 ms, 50 ms, 100 ms, 250 ms, 500 ms, 1 s, 2.5 s and 5 s, so a p95 above 500 ms is interpolated between wide buckets, and 5 s means 5 s or more.

**Peaks during the run**, at the end time, with `<d>` the run's length in minutes such as `17m`:

| What                   | Query                                                                                                                |
| ---------------------- | -------------------------------------------------------------------------------------------------------------------- |
| Container CPU          | `max_over_time((sum by (name) (rate(container_cpu_usage_seconds_total{job="cadvisor", name!=""}[5m])))[<d>:30s])`    |
| Container memory       | `max_over_time((sum by (name) (container_memory_working_set_bytes{job="cadvisor", name!=""}))[<d>:30s])`             |
| Host CPU               | `max_over_time((1 - avg(rate(node_cpu_seconds_total{job="node", mode="idle"}[5m])))[<d>:30s])`                       |
| Host available, lowest | `min_over_time(node_memory_MemAvailable_bytes{job="node"}[<d>])`                                                     |
| Swap in use, peak      | `max_over_time((node_memory_SwapTotal_bytes{job="node"} - node_memory_SwapFree_bytes{job="node"})[<d>:30s])`         |
| Swap in use            | `node_memory_SwapTotal_bytes{job="node"} - node_memory_SwapFree_bytes{job="node"}`, at the start and at the end time |

**The 5xx rate** is judged against 1% on k6's `server_errors` rate. It counts every 5xx, including the 502 and 504 responses Caddy gives when the backend doesn't answer, and every request that got no response, a timeout or connection error with status 0. **k6's p95** is `http_req_duration`'s `p(95)`. Both are in the summary file in `load-test/results/`, which isn't committed.

### What a result records

- the start and end times in UTC, stage's backend tag and the k6 image version
- the window script's sha256 and the commit SHA it was installed from
- the go/no-go check's output
- the abort limits used, and the step reached or where the run stopped
- p95 on the server with the query above and whether it stayed under 500 ms, the 5xx rate from k6 and whether it stayed under 1%, and k6's p95
- the peak CPU and memory of the containers and the host, and swap in use before, at its peak and after
- the row count of every table before the run and after the restore, copied from the window's log, and whether stage was restored
- that stage's backend has no CPU limit, and whether prod or Prometheus slowed down
- Grafana screenshots of latency, 5xx rate, CPU and memory in `docs/load-testing/`, cropped so that no login name shows, and a link to the run's time range: `https://grafana.mtogo.saldic.dev/d/mtogo?var-env=stage&from=<start in epoch ms>&to=<end in epoch ms>`
- when a target doesn't hold, where the system broke, with a link to a follow-up issue for each bottleneck

### 2026-11-30: 500 ms target not met

**Result:** stage did not handle 100 concurrent users within the target. p95 on the server was **3.58 s** against 500 ms. It stayed at about 0.1 s up to 75 users and crossed 500 ms at about 21:31:30Z, about a minute after the step to 100 users. k6 then stopped the run on its own at 21:37:03Z, when its p95 passed the 2000 ms abort limit. The 5xx rate was **0%** against 1%, and k6's p95 was **2005 ms**.

The order lists broke first: listing a restaurant's or a customer's orders took 5 s or more at p95, listing a delivery agent's 4.4 s. Every request waited for a database connection: all 10 were in use, with up to 41 requests waiting, so even browsing took 2.2 s. The droplet's CPU was at 100%.

#### The window

| What                | Value                                                                                                         |
| ------------------- | ------------------------------------------------------------------------------------------------------------- |
| Window              | 2026-11-30T20:57:46Z to 2026-11-30T21:43:31Z, log `/opt/mtogo/load-test/stage-20261130T205746Z.log`, mode 600 |
| Snapshot done       | 20:59:12Z                                                                                                     |
| Stage's backend tag | `7ba2452`                                                                                                     |
| k6 image            | `grafana/k6:1.4.2`                                                                                            |
| Window script       | sha256 `86453f234ed28f7699ad2d57207ed8d72235fadba413962d4e9e9c053560bc72`, from `7f9e4a6`                     |
| Abort limits        | 5xx rate above 5% or p95 above 2000 ms, checked after the first minute                                        |
| Restore started     | 21:42:02Z                                                                                                     |

Go/no-go check, right before the window:

```text
               total        used        free      shared  buff/cache   available
Mem:            1967        1117         111          16         939         850
Swap:           2047         306        1741
/stage-frontend-1 OOMKilled=false RestartCount=0
/stage-backend-1 OOMKilled=false RestartCount=0
/prod-frontend-1 OOMKilled=false RestartCount=0
/monitoring-prometheus-1 OOMKilled=false RestartCount=0
/monitoring-grafana-1 OOMKilled=false RestartCount=0
/monitoring-node-exporter-1 OOMKilled=false RestartCount=0
/monitoring-cadvisor-1 OOMKilled=false RestartCount=0
/prod-backend-1 OOMKilled=false RestartCount=0
/prod-db-1 OOMKilled=false RestartCount=0
/stage-db-1 OOMKilled=false RestartCount=0
/proxy-caddy-1 OOMKilled=false RestartCount=0
stage 200
prod 200
```

850 MiB available, every container at `OOMKilled=false RestartCount=0`, and stage and prod at 200: go.

#### Run 1: logins failed, doesn't count

21:02:35Z, for the full 17 minutes. The seed passwords were set in another terminal than the one running k6, so every login was refused: 12,088 of the 40,048 requests, and the customers, restaurant managers and delivery agents did nothing else. Only browsing was tested: k6's p95 was 45.7 ms with no server errors. The run judges neither target. The full profile now refuses to start without the passwords.

#### Run 2

From 21:24:19Z to 21:37:03Z, 12m44s. It reached 100 users at 21:30:24Z and stopped on p95 6m44s into the 10-minute hold.

| Measure                 | Value                                           | Target   |
| ----------------------- | ----------------------------------------------- | -------- |
| p95 on the server, hold | **3.58 s**                                      | < 500 ms |
| 5xx rate, k6            | **0%**, 0 of 23,682 requests, all checks passed | < 1%     |
| k6's p95                | 2005 ms, p99 5354 ms, median 58 ms, max 11.3 s  |          |
| Requests                | 31 per second on average, 125 MB received       |          |

k6's p95 is lower than the server's because it also covers the fast first steps of the run.

p95 on the server, at 2026-11-30T21:37:03Z over the 5-minute windows that lie fully inside the 6m44s of hold:

```promql
max_over_time((histogram_quantile(0.95, sum by (le) (rate(http_server_requests_seconds_bucket{job="backend", env="stage", uri=~"/v1/.*"}[5m]))))[1m44s:15s])
```

Per endpoint, with `sum by (le, method, uri)`, and the requests during the hold:

| Endpoint                                   | p95 on the server | Requests |
| ------------------------------------------ | ----------------- | -------- |
| `GET /v1/restaurant/orders`                | ≥ 5 s             | 317      |
| `GET /v1/customer/orders`                  | ≥ 5 s             | 472      |
| `GET /v1/delivery-agent/orders`            | 4.39 s            | 271      |
| `PATCH /v1/restaurant/orders/{id}`         | 3.81 s            | 317      |
| `PATCH /v1/delivery-agent/orders/{id}`     | 3.45 s            | 271      |
| `POST /v1/orders`                          | 3.32 s            | 475      |
| `GET /v1/customer/orders/{id}`             | 2.64 s            | 470      |
| `GET /v1/restaurants`                      | 2.21 s            | 6,257    |
| `GET /v1/restaurants/{restaurantId}/menus` | 2.19 s            | 6,261    |
| `POST /v1/users/login`                     | too few requests  | 6        |

#### Where it broke

- **The order lists.** The three list endpoints are the slowest, although they are called about 20 times less often than browsing. Each returns every order of the account without a limit. The restaurant's and the delivery agent's lists load each order's lines, and the customer's list each order's delivery address, with one more query per order. All k6 users of a role share one seeded account, so the lists grew through the whole run, and stage's database used a growing share of the CPU while the number of users stayed at 100. Follow-ups: #106 for the query per order, #107 for the lists without a limit.
- **Database connections.** Stage's backend used all 10 connections of its pool, with up to 41 requests waiting for one. Slow list queries held the connections, so browsing, which took 46 ms in run 1, took 2.2 s. The request rate peaked at about 40 per second and then fell while the users stayed at 100: the backend was saturated.
- **CPU.** The droplet's CPU reached 100% from about 21:35Z. Stage's backend peaked at 0.42 CPU cores and stage's database at 0.41.

The connections and the CPU have no follow-up issue of their own: the slow list queries held the connections and kept the database busy. A run after #106 and #107 shows whether they are still bottlenecks.

**The scenario builds a queue of its own.** 20 customers place orders faster than 4 delivery agents and 6 restaurant managers move them on: during the hold, 475 orders were placed, and the delivery agents made 271 moves, about 90 orders at three moves each. 84 orders were unassigned at the end. So the order lists grow during the run regardless of the backend, and a longer run at 100 users gets slower even with no other change. Real customers each have their own short list, but a restaurant's list grows with its history in the same way.

#### Memory, CPU and swap

Peaks over the run, at 21:37:03Z over 12m44s:

| Container                    | CPU, cores | Memory                         |
| ---------------------------- | ---------- | ------------------------------ |
| `stage-backend-1`            | 0.42       | 766.5 MiB of its 768 MiB limit |
| `stage-db-1`                 | 0.41       | 62.3 MiB                       |
| `proxy-caddy-1`              | 0.06       | 41.7 MiB                       |
| `prod-db-1`                  | 0.02       | 27.9 MiB                       |
| `monitoring-grafana-1`       | 0.01       | 149.5 MiB                      |
| `prod-backend-1`             | 0.01       | 107.3 MiB                      |
| `monitoring-prometheus-1`    | 0.005      | 69.9 MiB                       |
| `monitoring-cadvisor-1`      | 0.004      | 26.1 MiB                       |
| `monitoring-node-exporter-1` | 0.002      | 16.1 MiB                       |
| `prod-frontend-1`            | 0.008      | 2.3 MiB                        |
| `stage-frontend-1`           | 0.008      | 3.4 MiB                        |

- **Host CPU:** 99.9% at its peak.
- **Host available memory:** 332 MiB at its lowest, from 850 MiB at the go/no-go check.
- **Swap in use:** 306 MiB at the start, 425 MiB at its peak and at the end.
- **Stage's backend memory** rose from about 340 MiB and reached its limit at about 21:35:30Z. It spent 9.8 s in garbage collection pauses during the 6m44s of hold. No container was OOM-killed.

Stage's backend has a memory limit but no CPU limit, so during the run it could use the whole droplet's CPU. **Prod:** no request reached prod's backend during the run or in the same length of time before the window, so its latency can't be compared. Prod's backend and database used at most 0.02 CPU cores. **Prometheus** used at most 0.005 cores and kept scraping. The backends' own metrics endpoint was a symptom of the same saturation: its slowest scrape went from 0.018 s before the window to 1.89 s. Node Exporter's and cAdvisor's scrapes stayed fast, at most 0.30 s and 0.11 s, all within the 10 s timeout. Neither prod nor Prometheus shows a slowdown that calls for a CPU limit.

#### Restore

Stage's database was restored. The "Before" column comes from the log's `Row counts before the run`, and the "After" column from its `Row counts after the restore`. The window script found the row count of every table after the restore equal to the count before the run (`Row counts match.`), stage answered 200 on `/v1/features`, and the dump was deleted. Afterwards `/opt/mtogo/load-test/` held only the window script and the log.

| Table                   | Before | After |
| ----------------------- | ------ | ----- |
| `addresses`             | 2      | 2     |
| `commission_brackets`   | 4      | 4     |
| `commission_scales`     | 1      | 1     |
| `feature_maintenance`   | 2      | 2     |
| `flyway_schema_history` | 12     | 12    |
| `menu_items`            | 2      | 2     |
| `menus`                 | 2      | 2     |
| `order_feedback`        | 0      | 0     |
| `order_lines`           | 1      | 1     |
| `order_status_changes`  | 5      | 5     |
| `orders`                | 1      | 1     |
| `postal_codes`          | 2      | 2     |
| `restaurants`           | 2      | 2     |
| `roles`                 | 4      | 4     |
| `user_profiles`         | 4      | 4     |
| `users`                 | 4      | 4     |

#### Screenshots

[Grafana, run 2](https://grafana.mtogo.saldic.dev/d/mtogo?var-env=stage&from=1796073859000&to=1796074623000). Prometheus keeps the metrics until 2026-12-07.

![Latency and 5xx rate](load-testing/2026-11-30-run2-latency-5xx.png)
![Availability and request rate](load-testing/2026-11-30-run2-availability-requests.png)
![Container CPU and memory](load-testing/2026-11-30-run2-containers.png)
![Host CPU, memory and swap](load-testing/2026-11-30-run2-host.png)
![Orders](load-testing/2026-11-30-run2-orders.png)
![Unassigned orders](load-testing/2026-11-30-run2-unassigned-delivery.png)

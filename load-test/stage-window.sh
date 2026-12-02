#!/usr/bin/env bash
# The load test window on stage (#79): snapshot stage's database, wait for the k6 run, restore and check.
# Install and run it as described in docs/load-testing.md, as deploy, in a tmux session.
set -euo pipefail

readonly STAGE_DIR=/opt/mtogo/stage
readonly WORK_DIR=/opt/mtogo/load-test
readonly LOCK_FILE=/opt/mtogo/deploy.lock
readonly STAGE_URL=https://stage.mtogo.saldic.dev
readonly GUIDE=docs/load-testing.md
# The backend logs this at startup without the address register key (#111).
readonly REGISTER_OFF_LINE="Address register check is off"

fail() {
  echo "STOP: $*" >&2
  exit 1
}

[[ "$(id -un)" == deploy ]] || fail "run as deploy: sudo -u deploy $0"
[[ "$(stat -c '%U %a' "$WORK_DIR")" == "deploy 700" ]] || fail "$WORK_DIR must be owned by deploy with mode 700"

umask 077
STAMP="$(date -u +%Y%m%dT%H%M%SZ)"
readonly STAMP
readonly LOG="$WORK_DIR/stage-$STAMP.log"
readonly DUMP="$WORK_DIR/stage-$STAMP.dump"

# tee ignores the signals that stop the script, so the trap's messages still reach the log.
exec > >(
  trap '' INT TERM HUP
  exec tee -a "$LOG"
) 2>&1
TEE_PID=$!

# What the trap does depends on how far the window got.
STEP=start

# The same commands as the restore below, prefixed for a person to run.
manual_restore() {
  cat << EOF
  sudo -u deploy docker compose --project-directory $STAGE_DIR -f $STAGE_DIR/compose.yml stop backend
  sudo -u deploy docker compose --project-directory $STAGE_DIR -f $STAGE_DIR/compose.yml exec -T db psql -U mtogo -d postgres -v ON_ERROR_STOP=1 -c 'DROP DATABASE mtogo WITH (FORCE)' -c 'CREATE DATABASE mtogo OWNER mtogo'
  sudo -u deploy sh -c 'docker compose --project-directory $STAGE_DIR -f $STAGE_DIR/compose.yml exec -T db pg_restore -U mtogo -d mtogo --exit-on-error < $DUMP'
  sudo -u deploy docker compose --project-directory $STAGE_DIR -f $STAGE_DIR/compose.yml up -d --wait --wait-timeout 180 backend
Then check the row counts and /v1/features as described in Manual restore in $GUIDE, and delete the dump.
EOF
}

on_exit() {
  local status=$?
  trap - EXIT INT TERM HUP
  case "$STEP" in
    start)
      rm -f "$DUMP"
      echo "Stopped before the snapshot. Stage is unchanged and no dump is kept."
      ;;
    snapshot)
      rm -f "$DUMP"
      compose up -d --wait --wait-timeout 180 backend || echo "Starting stage's backend failed. Start it by hand."
      echo "Stopped during the snapshot. Stage's database is unchanged, its backend is started again and no dump is kept."
      ;;
    dumped)
      echo "Stopped before the restore. Stage's backend keeps running with the test data."
      echo "The dump is kept at $DUMP. To restore by hand:"
      manual_restore
      ;;
    restoring)
      # Bash runs the trap only after the running command, which may have started the backend again.
      compose stop backend || true
      echo "Stopped during the restore. Stage's backend stays stopped."
      echo "The dump is kept at $DUMP. To finish the restore by hand:"
      manual_restore
      ;;
    restored)
      echo "The restore ran, but a check after it failed. The dump is kept at $DUMP."
      echo "Compare the row counts above, and see Manual restore in $GUIDE."
      ;;
    finished) ;;
  esac
  echo "Exit status $status. Log: $LOG"
  # Let tee write the last lines before tmux closes the session.
  exec >&- 2>&-
  wait "$TEE_PID" 2> /dev/null || true
  exit "$status"
}
trap on_exit EXIT
trap 'exit 130' INT
trap 'exit 143' TERM
trap 'exit 129' HUP

compose() {
  docker compose --project-directory "$STAGE_DIR" -f "$STAGE_DIR/compose.yml" "$@"
}

utc_now() {
  date -u +%FT%TZ
}

# Stops unless the database container belongs to stage's compose project.
find_stage_db() {
  local id name project
  id="$(compose ps -q db)"
  [[ -n "$id" && "$id" != *$'\n'* ]] || fail "expected exactly one running db container in $STAGE_DIR"
  name="$(docker inspect -f '{{.Name}}' "$id")"
  name="${name#/}"
  project="$(docker inspect -f '{{index .Config.Labels "com.docker.compose.project"}}' "$id")"
  echo "Database container: $name, compose project: $project"
  [[ "$project" == stage && "$name" == stage-* ]] || fail "the database container is not stage's"
}

# One "table|rows" line per table in the public schema.
row_counts() {
  compose exec -T db psql -U mtogo -d mtogo -v ON_ERROR_STOP=1 -tA -c "
    SELECT table_name || '|' || (xpath('/row/c/text()',
      query_to_xml(format('SELECT count(*) AS c FROM public.%I', table_name), false, true, '')))[1]::text
    FROM information_schema.tables
    WHERE table_schema = 'public' AND table_type = 'BASE TABLE'
    ORDER BY table_name"
}

echo "Window $STAMP. Log: $LOG"
echo "Script sha256: $(sha256sum "$(readlink -f "${BASH_SOURCE[0]}")" | cut -d' ' -f1)"

# The same lock deploy.sh takes, so a deployment waits until the window is over.
exec 9> "$LOCK_FILE"
if ! flock -n 9; then
  echo "A deployment holds the deploy lock. Waiting for it to finish..."
  flock 9
fi
echo "Holding the deploy lock."

find_stage_db
BACKEND_ID="$(compose ps -q backend)"
[[ -n "$BACKEND_ID" ]] || fail "stage's backend is not running"
echo "Backend: $(docker inspect -f '{{.Config.Image}}' "$BACKEND_ID")"

# The backend is stopped, so the row counts and the dump come from the same idle database.
STEP=snapshot
echo "Snapshot at $(utc_now). Stage is down for about a minute."
compose stop backend
BEFORE="$(row_counts)"
compose exec -T db pg_dump -U mtogo -d mtogo -Fc > "$DUMP"
compose exec -T db pg_restore --list < "$DUMP" > /dev/null
# An empty key set here wins over stage's .env, so the load test never spends the address register's quota.
# The restore starts the backend with the key again.
BACKEND_UP_AT="$(utc_now)"
ADDRESS_REGISTER_API_KEY='' compose up -d --wait --wait-timeout 180 backend
# Read into a variable first: grep -q under pipefail could fail the pipe it stops reading.
BACKEND_LOG="$(compose logs --no-color --since "$BACKEND_UP_AT" backend)"
grep -qF "$REGISTER_OFF_LINE" <<< "$BACKEND_LOG" \
  || fail "stage's backend did not log '$REGISTER_OFF_LINE', so the load test could call the address register"
echo "Stage's backend runs without the address register key until the restore."
STEP=dumped
echo "Dump $DUMP checked ($(stat -c %s "$DUMP") bytes, mode $(stat -c %a "$DUMP"))."
echo "Row counts before the run:"
echo "$BEFORE"
echo "Start time (UTC): $(utc_now)"
echo
echo "Start k6 now. The restore removes everything done on stage from here on."

answer=
until [[ "$answer" == restore ]]; do
  read -r -p "Type restore once k6 has finished or stopped: " answer
done

STEP=restoring
echo "Restoring at $(utc_now). Stage is down for about a minute."
compose stop backend
find_stage_db
compose exec -T db psql -U mtogo -d postgres -v ON_ERROR_STOP=1 -c 'DROP DATABASE mtogo WITH (FORCE)' -c 'CREATE DATABASE mtogo OWNER mtogo'
compose exec -T db pg_restore -U mtogo -d mtogo --exit-on-error < "$DUMP"
compose up -d --wait --wait-timeout 180 backend
STEP=restored

AFTER="$(row_counts)"
echo "Row counts after the restore:"
echo "$AFTER"
[[ "$AFTER" == "$BEFORE" ]] || fail "the row counts differ from before the run"
echo "Row counts match."

features=000
for _ in 1 2 3 4 5 6; do
  features="$(curl -s -o /dev/null -m 10 -w '%{http_code}' "$STAGE_URL/v1/features" || true)"
  [[ "$features" == 200 ]] && break
  sleep 5
done
[[ "$features" == 200 ]] || fail "$STAGE_URL/v1/features answered $features"
echo "$STAGE_URL/v1/features answered 200."

rm "$DUMP"
STEP=finished
echo "Dump deleted. Stage is restored."
echo "End time (UTC): $(utc_now)"

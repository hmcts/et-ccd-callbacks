#!/usr/bin/env bash
# Run the legacy TTL clear batch task against local CFTLib or a deployed et-cos DB.
# Usage from repo root:
#   ./bin/tasks/ClearCaseTtlTask.sh              # dry-run (default)
#   CRON_CLEAR_CASE_TTL_DRY_RUN=false ./bin/tasks/ClearCaseTtlTask.sh   # live clear
#
# Ensure CFTLib env is loaded (source ./bin/set_env.sh) and the app can reach CCD + et_cos Postgres.
set -eu

SERVER_PORT=4551 TASK_NAME=ClearCaseTtlTask SPRING_PROFILES_ACTIVE=cftlib \
  CRON_CLEAR_CASE_TTL_DRY_RUN="${CRON_CLEAR_CASE_TTL_DRY_RUN:-true}" \
  ./gradlew bootRun
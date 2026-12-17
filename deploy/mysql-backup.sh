#!/usr/bin/env bash
set -eu -o pipefail
umask 077
cd /backups

# Only publish a complete dump after Flyway has initialized the application schema.
backup() {
  local today="$1" output="reservation-$1.sql.gz"
  local -a connection=(-h "$MYSQL_HOST" -u "$MYSQL_USER" "$MYSQL_DATABASE")
  if [[ ! -s "$output" ]]; then
    mysql "${connection[@]}" -e "SELECT id FROM audit_log LIMIT 0"
    mysqldump --single-transaction --quick --no-tablespaces --set-gtid-purged=OFF \
      "${connection[@]}" | gzip > "$output.part"
    gzip -t "$output.part"
    mv "$output.part" "$output"
    echo "Database backup completed for $today"
    if [[ "${RMS_PRUNE_AUDIT:-false}" == "true" ]]; then
      mysql "${connection[@]}" -e "DELETE FROM audit_log WHERE created_at < CURRENT_TIMESTAMP - INTERVAL 180 DAY"
    fi
  fi

  # Limit rotation to files created by this job, including after missed runs.
  local cutoff
  cutoff=$(date -d "$today -13 days" +%F)
  for dump in reservation-????-??-??.sql.gz; do
    if [[ -f "$dump" && "$dump" < "reservation-$cutoff.sql.gz" ]]; then
      rm -- "$dump"
    fi
  done
}

while true; do
  backup "$(date +%F)"
  if [[ "${1:-}" == "--once" ]]; then exit 0; fi
  sleep 3600
done

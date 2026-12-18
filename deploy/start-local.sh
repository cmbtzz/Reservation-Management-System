#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
export MSYS_NO_PATHCONV=1
if [[ ! -e .env ]]; then
  (umask 077; printf 'DB_PASSWORD=%s\nDB_ROOT_PASSWORD=%s\n' "$(openssl rand -hex 24)" "$(openssl rand -hex 24)" > .env)
fi
if ! grep -q '^RMS_JWT_SECRET=' .env; then
  printf '\nRMS_JWT_SECRET=%s\n' "$(openssl rand -hex 32)" >> .env
fi
mkdir -p deploy/tls
if [[ ! -s deploy/tls/tls.key || ! -s deploy/tls/tls.crt ]]; then
  openssl req -x509 -newkey rsa:2048 -nodes -days 30 -subj '/CN=localhost' -addext 'subjectAltName=DNS:localhost,IP:127.0.0.1' -keyout deploy/tls/tls.key -out deploy/tls/tls.crt
fi
if (( $# == 0 )); then
  set -- --build
fi
docker compose up -d "$@"

# The backend starts serving requests only after Flyway has finished.
deadline=$((SECONDS + 180))
until docker compose exec -T backend curl -fsS --max-time 3 http://127.0.0.1:8080/api/v1/health >/dev/null 2>&1; do
  if (( SECONDS >= deadline )); then
    echo "后端未就绪，管理员初始化失败。请检查 docker compose logs backend db" >&2
    exit 1
  fi
  sleep 2
done

run_mysql() {
  docker compose exec -T db sh -c 'MYSQL_PWD="$MYSQL_PASSWORD" exec mysql --default-character-set=utf8mb4 -N -B -u"$MYSQL_USER" "$MYSQL_DATABASE"'
}

init_admin() {
  local role hash
  role=$(run_mysql <<< "SELECT role FROM user_account WHERE account='admin';")
  case "$role" in
    ADMIN) echo "管理员 admin 已存在，保留原密码和状态。"; return 0 ;;
    "") ;;
    *) echo "账号 admin 已被非管理员占用，未修改该账号。" >&2; exit 1 ;;
  esac

  hash=${RMS_ADMIN_PASSWORD_HASH:-}
  if [[ -z $hash && -f deploy/admin.bcrypt ]]; then
    hash=$(<deploy/admin.bcrypt)
    hash=${hash%$'\r'}
  fi
  if [[ ! $hash =~ ^[$]2[aby][$](0[4-9]|[12][0-9]|3[01])[$][./A-Za-z0-9]{53}$ ]]; then
    echo "缺少有效的管理员 BCrypt 哈希。请配置 deploy/admin.bcrypt 或导出 RMS_ADMIN_PASSWORD_HASH 后重试。" >&2
    exit 1
  fi
  {
    printf "SET @rms_admin_password_hash = '%s';\n" "$hash"
    cat deploy/init-admin.sql
  } | run_mysql
  echo "已创建管理员 admin。"
}

init_admin
run_mysql < deploy/init-venues.sql
run_mysql < deploy/init-demo.sql

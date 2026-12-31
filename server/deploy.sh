#!/usr/bin/env bash
# Puts the last commit on the server. Runs from Git Bash on Windows too.
#   DEPLOY_HOST=user@server DEPLOY_KEY=~/.ssh/key bash server/deploy.sh
# It only touches its own folder, image and containers.
set -euo pipefail
cd "$(dirname "$0")"
: "${DEPLOY_HOST:?DEPLOY_HOST=user@server}"
dir=${DEPLOY_DIR:-apps/darwish-caller}
port=${DEPLOY_PORT:-8130}
on_server() { ssh -o ConnectTimeout=15 ${DEPLOY_KEY:+-i "$DEPLOY_KEY"} "$DEPLOY_HOST" "$@"; }

if [ -n "$(git status --porcelain -- .)" ]; then
  echo "فيه تعديلات لسه من غير commit، ومش هتترفع." >&2
  exit 1
fi

git show HEAD:./compose.yml | on_server "mkdir -p '$dir/backups' '$dir/downloads' && cat > '$dir/compose.yml'"

# First time: make the settings, with fresh secrets. Later runs leave the file as it is.
on_server "cd '$dir' && PORT_WANTED=$port bash -s" <<'REMOTE'
set -euo pipefail
random() { head -c 32 /dev/urandom | base64 | tr -d '\n'; }
if [ ! -f .env ]; then
  if (exec 3<>"/dev/tcp/127.0.0.1/$PORT_WANTED") 2>/dev/null; then
    echo "البورت $PORT_WANTED مشغول على السيرفر. اختار غيره في DEPLOY_PORT." >&2
    exit 1
  fi
  umask 077
  cat > .env <<ENV
NODE_ENV=production
PORT=$PORT_WANTED
TRUST_PROXY=1
PHONE_PEPPER=$(random)
NAMES_KEY=$(random)
POSTGRES_PASSWORD=$(random | tr -d '/+=')
OTP_PROVIDER=whatsapp
OTP_URL=http://127.0.0.1:3020
OTP_API_KEY=
ENV
  echo "اتعمل ملف .env بمفاتيح جديدة. احفظ نسخة منه في مكان آمن بعيد عن السيرفر."
fi
if ! grep -q '^OTP_API_KEY=.' .env; then
  echo "ناقص مفتاح خدمة الأكواد: حطه بعد OTP_API_KEY= في $PWD/.env وشغّل السكريبت تاني." >&2
  exit 2
fi
REMOTE

git archive --format=tar HEAD . | on_server "docker build -q -t darwish-caller:latest -"

on_server "cd '$dir' && bash -s" <<'REMOTE'
set -euo pipefail
docker compose up -d
port=$(grep '^PORT=' .env | cut -d= -f2)
for _ in $(seq 30); do
  if curl -fsS "http://127.0.0.1:$port/health" 2>/dev/null; then
    echo
    echo "السيرفر شغال على 127.0.0.1:$port"
    exit 0
  fi
  sleep 2
done
docker compose logs --tail 30 app
exit 1
REMOTE

#!/usr/bin/env bash
set -Eeuo pipefail
umask 077
[[ $(id -u) = 0 ]] || { echo "Run as root."; exit 1; }
src="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
base=/opt/dash
[[ -f "$src/dash.jar" && -f "$src/www/index.html" ]] || { echo "Release files missing"; exit 1; }
[[ -f "$base/dash.jar" && -d "$base/www" && -d "$base/data" ]] || { echo "Existing Orbit installation not found at $base"; exit 1; }
service=""
for candidate in orbit.service dash.service; do
  if systemctl is-active --quiet "$candidate" && [[ "$(systemctl show -p ExecStart --value "$candidate")" == *"$base/dash.jar"* ]]; then
    service="$candidate"
    break
  fi
done
[[ -n "$service" ]] || { echo "Active Orbit systemd service not found; no changes made."; exit 1; }
command -v curl >/dev/null
exec 9>"$base/.orbit-deploy.lock"
flock -n 9 || { echo "Another deployment is running."; exit 1; }
backup="$(mktemp -d "$base/backup-$(date +%Y%m%d-%H%M%S)-XXXXXX")"
cp -a "$base/dash.jar" "$backup/dash.jar"
cp -a "$base/www" "$backup/www"
stage="$(mktemp -d "$base/stage-XXXXXX")"
cp -a "$base/www" "$stage/www"
cp -a "$src/www/." "$stage/www/"
chmod -R a+rX "$stage/www"
cp -p "$base/dash.jar" "$stage/dash.jar"
cat "$src/dash.jar" > "$stage/dash.jar"
stopped=0
swapped=0
rollback() {
  rc=$?
  trap - EXIT
  if (( rc != 0 && stopped )); then
    echo "Deployment failed; restoring previous application."
    systemctl stop "$service" || true
    if (( swapped )); then
      cp -a "$backup/dash.jar" "$base/dash.jar"
      if [[ -d "$base/www" ]]; then mv "$base/www" "$stage/www.failed"; fi
      cp -a "$backup/www" "$base/www"
    fi
    systemctl start "$service" || true
    echo "Backup retained: $backup"
  fi
  exit "$rc"
}
trap rollback EXIT
systemctl stop "$service"
stopped=1
cp -a "$base/data" "$backup/data"
swapped=1
mv "$base/www" "$stage/www.previous"
mv "$stage/www" "$base/www"
mv -f "$stage/dash.jar" "$base/dash.jar"
systemctl start "$service"
healthy=0
for i in {1..40}; do
  if curl -fsS --max-time 3 http://127.0.0.1:8100/api/auth/state >/dev/null && systemctl is-active --quiet "$service"; then
    healthy=1; break
  fi
  sleep 2
done
(( healthy )) || { echo "Backend health check failed"; exit 1; }
curl -fsS --max-time 15 https://orbit.bambird.top/api/auth/state >/dev/null
curl -fsS --max-time 15 https://orbit.bambird.top/ | grep -F "$(grep -oE 'assets/[^" ]+\.js' "$src/www/index.html" | head -n1)" >/dev/null
stopped=0
trap - EXIT
echo "Orbit deployed successfully. Backup: $backup"
echo "URL: https://orbit.bambird.top/"

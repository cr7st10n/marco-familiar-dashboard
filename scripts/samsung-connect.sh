#!/bin/bash
# Conecta por Wi-Fi con la tablet Samsung (depuración inalámbrica) y escribe en la salida su dirección «IP:puerto»,
# para usarla así:
#   ANDROID_SERIAL=$(scripts/samsung-connect.sh) scripts/install-samsung.sh --build
#
# Android elige un puerto al azar cada vez que enciende la depuración inalámbrica (al arrancar o al cambiar de red),
# así que se busca: primero por mDNS (la tablet lo anuncia en la red) y, si no contesta, probando puertos en su IP.
# La IP es la reservada en el router: TABLET_IP en scripts/config.local (o como variable de entorno).
set -euo pipefail

HERE="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
ENV_TABLET_IP="${TABLET_IP-}"
# shellcheck source=/dev/null
[ -f "$HERE/scripts/config.local" ] && . "$HERE/scripts/config.local"
TABLET_IP="${ENV_TABLET_IP:-${TABLET_IP:-}}"
if [ -z "$TABLET_IP" ]; then echo "Falta TABLET_IP en scripts/config.local" >&2; exit 1; fi

say() { echo "$*" >&2; }
connected() { adb -s "$1" get-state 2>/dev/null | grep -qx device; }

# ¿Ya conectada?
while read -r serial state _; do
    if [ "$state" = "device" ] && [ "${serial%%:*}" = "$TABLET_IP" ]; then echo "$serial"; exit 0; fi
done < <(adb devices | tail -n +2)

# 1) mDNS
PORT="$(adb mdns services 2>/dev/null | awk -v ip="$TABLET_IP" '/_adb-tls-connect/ { split($NF, a, ":"); if (a[1] == ip) { print a[2]; exit } }')"

# 2) Probar puertos (Android usa el rango efímero, 30000–50000)
if [ -z "$PORT" ]; then
    say "mDNS no contesta: buscando el puerto en $TABLET_IP (tarda unos segundos)…"
    PORT="$(seq 30000 50000 | xargs -P 200 -I{} sh -c "nc -z -w1 $TABLET_IP {} 2>/dev/null && echo {}" | head -1 || true)"
fi

if [ -z "$PORT" ]; then
    say "No encuentro la depuración inalámbrica en $TABLET_IP. ¿Está encendida la tablet y en el Wi-Fi de casa?"
    exit 1
fi

adb connect "$TABLET_IP:$PORT" >&2
if connected "$TABLET_IP:$PORT"; then
    echo "$TABLET_IP:$PORT"
else
    say "Conexión rechazada en $TABLET_IP:$PORT: hace falta emparejar este equipo (ver docs/SAMSUNG.md)."
    exit 1
fi

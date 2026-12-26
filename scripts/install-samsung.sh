#!/bin/bash
# Instala el dashboard en una Samsung Galaxy Tab A11+ (SM-X230, Android 16) y la deja en modo quiosco.
# Es la versión para tablets Samsung de scripts/install.sh (que es solo para el XORO, con root).
#
# Requisitos (ver docs/SAMSUNG.md):
#   - Tablet SIN ninguna cuenta (ni Google ni Samsung): Android no permite Device Owner con cuentas.
#   - «Bloqueador automático» desactivado y «Depuración USB» activada. Conectada por USB la primera vez.
#
# Lo que el XORO tiene y aquí no se puede (la Samsung no tiene root ni deja tocar /system):
#   - copia de la eMMC (no hace falta: tablet nueva; se vuelve a fábrica con «Restablecer»),
#   - cortafuegos por app (iptables): en su lugar se quitan las apps preinstaladas que salen a Internet,
#   - logo de arranque propio y ADB por Wi-Fi permanente en el 5555.
#
# Idempotente: se puede repetir para actualizar la app.
# Uso: scripts/install-samsung.sh [--build]
#   --build  compila la release antes de instalar (si no, usa la última compilada)
# Variables: ROTATION (1 = apaisada con la cámara arriba a la izquierda, por defecto; 3 = girada 180°), FORCE=1.
set -euo pipefail

HERE="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
PKG=com.lito.planify.dashboard
APK="$HERE/android/app/build/outputs/apk/release/app-release.apk"
ROTATION="${ROTATION:-1}"
BUILD=0
for arg in "$@"; do
    case "$arg" in
        --build) BUILD=1 ;;
        *) echo "Opción desconocida: $arg"; exit 1 ;;
    esac
done

step() { echo; echo "==> $*"; }
sh() { adb shell "$@" | tr -d '\r'; }

step "Dispositivo"
adb get-state >/dev/null
MAKER="$(sh getprop ro.product.manufacturer)"
MODEL="$(sh getprop ro.product.model)"
echo "$(sh getprop ro.serialno) · $MAKER $MODEL · Android $(sh getprop ro.build.version.release)"
if [ "$MAKER" != "samsung" ] || [ "$MODEL" != "SM-X230" ]; then
    if [ "${FORCE:-0}" != "1" ]; then
        echo "No es la Galaxy Tab A11+ (SM-X230). Usa FORCE=1 si es otra Samsung parecida."
        exit 1
    fi
fi

if [ "$BUILD" = "1" ] || [ ! -f "$APK" ]; then
    step "Compilando la release"
    (cd "$HERE/android" && ./gradlew -q :app:assembleRelease)
fi

step "Instalando $PKG"
adb install -r "$APK"
sh sync
# Tras un corte de luz justo después de instalar, el XORO acabó con dos copias de la APK: comprobarlo siempre
COPIES="$(sh pm path "$PKG" | grep -c '^package:' || true)"
echo "Copias de la APK: $COPIES"

step "Device Owner"
if grep -q "admin=ComponentInfo{$PKG/" <<<"$(sh dumpsys device_policy)"; then
    echo "Ya es Device Owner"
else
    ACCOUNTS="$(grep -c 'Account {' <<<"$(sh dumpsys account)" || true)"
    if [ "$ACCOUNTS" != "0" ]; then
        echo "Hay $ACCOUNTS cuenta(s) en la tablet: Android no permite Device Owner con cuentas."
        exit 1
    fi
    sh dpm set-device-owner "$PKG/.admin.AdminReceiver"
fi
sh cmd package set-home-activity "$PKG/.MainActivity" >/dev/null
# Botón flotante para volver de Ajustes de Android
sh appops set "$PKG" SYSTEM_ALERT_WINDOW allow
# Botón "Apagar o reiniciar": un servicio de accesibilidad abre el menú de apagado de Android
sh settings put secure enabled_accessibility_services "$PKG/$PKG.admin.PowerMenuService"
sh settings put secure accessibility_enabled 1

step "Quitando apps preinstaladas (reversible: cmd package install-existing <app>)"
# Sin root no hay cortafuegos: lo que no está no puede salir a Internet ni despertar la tablet.
# Se quitan solo para el usuario 0; la APK sigue en el sistema y se recupera con install-existing.
# No se tocan Google Play, sus servicios, Ajustes ni el teclado.
# La lista se lee una vez: con pipefail, «pm list | grep -q» falla a veces (grep cierra antes y pm recibe SIGPIPE).
INSTALLED="$(sh pm list packages)"
for p in com.netflix.mediaclient com.spotify.music com.zhiliaoapp.musically \
         com.microsoft.office.outlook com.microsoft.office.officehubrow com.microsoft.skydrive com.microsoft.appmanager \
         com.google.android.youtube com.google.android.apps.youtube.music com.google.android.videos \
         com.google.android.gm com.google.android.apps.maps com.google.android.apps.photos \
         com.google.android.apps.docs com.google.android.apps.tachyon com.google.android.apps.messaging \
         com.google.android.apps.bard com.google.android.apps.aiwallpapers \
         com.samsung.ecomm.global.gbr com.samsung.android.tvplus com.samsung.sree com.samsung.android.voc \
         com.samsung.android.app.spage com.samsung.android.oneconnect com.samsung.android.homemode \
         com.samsung.android.galaxycontinuity com.samsung.android.app.find \
         com.samsung.android.game.gamehome com.samsung.android.game.gametools \
         com.sec.android.app.shealth com.sec.android.app.kidshome com.samsung.android.kidsinstaller \
         com.sec.android.app.sbrowser com.samsung.android.smartswitchassistant; do
    if grep -qx "package:$p" <<<"$INSTALLED"; then
        echo "  $p: $(sh pm uninstall -k --user 0 "$p")"
    fi
done

step "Ajustes del sistema"
# accelerometer_rotation 0 + user_rotation: en Android 16 las apps (targetSdk 36+) ya no pueden imponer la
# orientación en pantallas grandes, y la posición natural de esta tablet es vertical: la fija el sistema.
for kv in "global auto_time 1" "global auto_time_zone 1" \
          "global power_sounds_enabled 0" "global stay_on_while_plugged_in 7" \
          "global wifi_scan_always_enabled 0" "global ble_scan_always_enabled 0" \
          "global window_animation_scale 0" "global transition_animation_scale 0" "global animator_duration_scale 0" \
          "secure charging_sounds_enabled 0" "secure location_mode 0" "secure immersive_mode_confirmations confirmed" \
          "system lockscreen_sounds_enabled 0" "system screen_brightness_mode 0" \
          "system accelerometer_rotation 0" "system user_rotation $ROTATION" \
          "system screen_off_timeout 2147483647"; do
    sh settings put $kv
done
echo "Zona horaria $(sh getprop persist.sys.timezone) · giro $ROTATION"
sh svc bluetooth disable >/dev/null 2>&1 || true
sh locksettings set-disabled true >/dev/null 2>&1 || true

step "ADB por Wi-Fi (depuración inalámbrica)"
# La app la vuelve a encender cuando Android la apaga (al reiniciar o al cambiar de red): ver admin/AdbWifi.kt.
# Para conectar después: ANDROID_SERIAL=$(scripts/samsung-connect.sh) scripts/install-samsung.sh
sh pm grant "$PKG" android.permission.WRITE_SECURE_SETTINGS
# Android revoca las claves ADB que no se usan en 7 días: sin caducidad, porque se actualiza de vez en cuando
sh settings put global adb_allowed_connection_time 0
sh settings put global adb_wifi_enabled 1
echo "Activada. La primera vez la tablet pregunta si se permite en esta red: «Permitir siempre en esta red»."

step "Arrancando el dashboard"
sh am start -n "$PKG/.MainActivity" >/dev/null
echo "Listo. Activa a mano «Protección de la batería» (Ajustes → Batería): la tablet estará siempre enchufada."

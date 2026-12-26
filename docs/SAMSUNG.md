# Tablet Samsung Galaxy Tab A11+ en lugar del marco

Desde diciembre de 2026 el dashboard de la pared es una **Samsung Galaxy Tab A11+ Wi-Fi (SM-X230, Android 16,
1920×1200)**: la misma resolución que el XORO y que el AVD del emulador, así que la app no cambia.

A diferencia del XORO, la Samsung no tiene root ni deja tocar `/system`. Por eso tiene su propio instalador,
[`scripts/install-samsung.sh`](../scripts/install-samsung.sh), sin copia de la eMMC, cortafuegos, logo de arranque ni
ADB fijo en el 5555.

## Preparar la tablet (nueva o recién restablecida)

1. Asistente inicial: Wi-Fi de casa y **omitir** la cuenta de Google, la de Samsung y el bloqueo de pantalla. Con una
   sola cuenta, Android no deja poner la app como Device Owner y habría que restablecer.
2. **Ajustes → Seguridad y privacidad → Bloqueador automático:** apagarlo y apagar también **«Activar
   automáticamente»**. Si no, se vuelve a encender a los 30 minutos y bloquea ADB por USB y por Wi-Fi. Esa opción solo
   se cambia a mano: `settings put secure rampart_auto_enabled_switch_enabled 0` no se queda.
3. **Opciones de desarrollador** (7 toques en «Número de compilación») → **Depuración USB**.
4. **Wi-Fi → rueda de la red → Ver más → Tipo de dirección MAC → MAC del teléfono**, y en el router reserva la IP
   para esa MAC. Si le das la IP que tenía el marco, nginx, ufw y `dashboard.properties` no cambian. Apúntala como
   `TABLET_IP` en `scripts/config.local`.
5. **Ajustes → Batería → Protección de la batería → Máxima** (para al 80 %): la tablet está siempre enchufada.
6. Conectarla al servidor por USB y aceptar la depuración con **«Permitir siempre desde este ordenador»**.

## Instalar

```sh
ANDROID_SERIAL=<serie-usb> scripts/install-samsung.sh --build
```

Hace lo siguiente: instala la release, la pone como Device Owner y HOME (quiosco), quita para el usuario 0 las apps
preinstaladas que salen a Internet (se recuperan con `cmd package install-existing <app>`), fija los ajustes
(horizontal con `user_rotation`, porque Android 16 ya no deja a la app imponer la orientación en pantallas grandes;
sin sonidos, Bluetooth ni ubicación) y enciende la depuración inalámbrica.

Dentro del quiosco se pueden abrir los Ajustes de Android y dos apps de Samsung que son páginas de Ajustes: el
Bloqueador automático (`com.samsung.android.rampart`) y Batería (`com.samsung.android.lool`).

## Actualizar por Wi-Fi

La primera vez hay que **vincular** el servidor. La clave autorizada por USB no vale para la depuración inalámbrica.
Ajustes → Opciones de desarrollador → Depuración inalámbrica → «Vincular dispositivo con código de vinculación», y
luego `adb pair <ip-de-la-tablet>:<puerto-de-vinculación> <código>`. Se hace una sola vez y aguanta los reinicios.
`install-samsung.sh` pone `adb_allowed_connection_time 0` para que Android no olvide la clave a los 7 días sin uso.

Después:

```sh
ANDROID_SERIAL=$(scripts/samsung-connect.sh) scripts/install-samsung.sh --build
```

Android apaga la depuración inalámbrica al reiniciar y cada vez que cambia la red, y abre un puerto distinto cada vez.
La app la vuelve a encender ([`admin/AdbWifi.kt`](../android/app/src/main/java/com/lito/planify/dashboard/admin/AdbWifi.kt),
con `WRITE_SECURE_SETTINGS` concedido por `pm grant`). `samsung-connect.sh` busca el puerto por mDNS o, si no contesta,
probando puertos en la IP de la tablet.

## Volver atrás

Ajustes → Administración general → Restablecer → Restablecer datos de fábrica. La tablet queda como nueva.

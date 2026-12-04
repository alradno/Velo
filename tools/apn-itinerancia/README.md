# APN en itinerancia

Herramientas del Mac para un fallo concreto del OPPO: cada actualización de ColorOS reconstruye la tabla de APN y la de Movistar vuelve a pedir IPv4/IPv6 en itinerancia. En esa situación la red visitada solo entrega IPv6, sin NAT64, y el móvil se queda sin Internet. El arreglo es dejar el «protocolo de itinerancia» de esa APN en IPv4.

Android reserva la escritura de APN a apps del sistema y del operador, así que Velo no puede corregirlo: solo lo detecta y abre la pantalla (ver el README principal). Por adb sí se puede, porque el usuario `shell` tiene `WRITE_APN_SETTINGS`.

- `reparar-apn.sh`: localiza la APN por operador, nombre y tipo (no por su número interno), la corrige si hace falta, comprueba que el cambio quedó escrito y, si los datos están conectados sin IPv4, los reconecta. `--comprobar` solo informa. Si no hay exactamente una APN que coincida, no escribe nada.
- `instalar-agente.sh`: instala un agente de launchd que ejecuta `reparar-apn.sh --auto` cada cinco minutos. Solo actúa si el servidor adb ya está en marcha y el móvil está conectado; no arranca adb por su cuenta. Copia el script a `~/Library/Application Support/velo-apn/` y registra los cambios en `~/Library/Logs/velo-apn.log`. `--quitar` lo desinstala. Tras editar el script, volver a ejecutar el instalador.

El modelo, el operador, la APN y el protocolo se cambian con variables de entorno; están descritas al principio de `reparar-apn.sh`.

Probado el 4/12/2026 en un CPH2913 con Android 17: detección, escritura, verificación y pasada del agente, simulando el restablecimiento con la APN real. La reconexión automática de los datos no se pudo probar en vivo porque el móvil estaba en Wi-Fi.

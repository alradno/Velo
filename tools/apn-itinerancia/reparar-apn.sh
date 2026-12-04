#!/bin/bash
# Repara por adb el «protocolo de itinerancia» de la APN de datos de un móvil.
#
# Caso de origen: tras cada actualización de ColorOS, la APN de Movistar vuelve
# a IPv4/IPv6 en itinerancia; en esa situación la red solo entrega IPv6 y el
# móvil se queda sin Internet. El arreglo es dejar ese protocolo en IPv4 (IP).
#
# La APN se localiza por sus datos (operador, nombre de APN, tipo «default» y
# sin OMV), nunca por su número interno, que puede cambiar al reconstruirse la
# tabla. Si no hay exactamente una coincidencia, no se escribe nada.
#
# Uso:
#   reparar-apn.sh               comprueba y repara si hace falta
#   reparar-apn.sh --comprobar   solo informa; no escribe
#   reparar-apn.sh --auto        para launchd: no arranca el servidor adb y
#                                calla si no hay nada que hacer
#
# Ajustes por variables de entorno (valores por defecto entre paréntesis):
#   ADB (~/Library/Android/sdk/platform-tools/adb)  APN_MODELO (CPH2913)
#   APN_NUMERIC (21407)  APN_NOMBRE (telefonica.es)  APN_PROTOCOLO (IP)
#
# Códigos de salida: 0 correcto o nada que hacer · 1 uso · 2 sin adb o sin
# móvil · 3 APN no identificada · 4 la escritura no se aplicó · 5 hace falta
# reparar (solo con --comprobar).

set -u

ADB="${ADB:-$HOME/Library/Android/sdk/platform-tools/adb}"
MODELO="${APN_MODELO:-CPH2913}"
NUMERIC="${APN_NUMERIC:-21407}"
APN="${APN_NOMBRE:-telefonica.es}"
PROTOCOLO="${APN_PROTOCOLO:-IP}"
URI="content://telephony/carriers"

modo="reparar"
case "${1:-}" in
    "") ;;
    --comprobar) modo="comprobar" ;;
    --auto) modo="auto" ;;
    *) echo "Uso: $(basename "$0") [--comprobar | --auto]" >&2; exit 1 ;;
esac

# En modo --auto solo se habla cuando pasa algo; cada línea lleva la fecha.
decir() { if [ "$modo" = "auto" ]; then echo "$(date '+%Y-%m-%d %H:%M:%S') $*"; else echo "$*"; fi; }
detalle() { [ "$modo" = "auto" ] || echo "$*"; }
fallo() { local codigo="$1"; shift; decir "ERROR: $*" >&2; exit "$codigo"; }

# Límite de tiempo por orden: un móvil que se desconecta a medias no deja
# colgado al agente de launchd.
limite() { local segundos="$1"; shift; perl -e 'alarm shift; exec @ARGV' "$segundos" "$@"; }
movil() { limite 30 "$ADB" -s "$SERIE" shell "$@" 2>/dev/null | tr -d '\r'; }

for valor in "$NUMERIC" "$APN" "$PROTOCOLO" "$MODELO"; do
    case "$valor" in *[!A-Za-z0-9._-]*|"") fallo 1 "valor de configuración no admitido: «$valor»" ;; esac
done

if [ ! -x "$ADB" ]; then
    [ "$modo" = "auto" ] && exit 0
    fallo 2 "no encuentro adb en $ADB"
fi
# El agente no debe arrancar el servidor adb por su cuenta: si no está en
# marcha, el móvil no puede estar conectado y no hay nada que hacer.
if [ "$modo" = "auto" ] && ! nc -z 127.0.0.1 5037 >/dev/null 2>&1; then exit 0; fi

SERIE=""
for candidato in $(limite 20 "$ADB" devices 2>/dev/null | awk 'NR>1 && $2=="device" {print $1}'); do
    if [ "$(limite 10 "$ADB" -s "$candidato" shell getprop ro.product.model 2>/dev/null | tr -d '\r')" = "$MODELO" ]; then
        SERIE="$candidato"; break
    fi
done
if [ -z "$SERIE" ]; then
    [ "$modo" = "auto" ] && exit 0
    fallo 2 "no hay ningún $MODELO conectado y autorizado por adb"
fi

# type puede ser «default» o una lista que lo contenga.
DONDE="numeric='$NUMERIC' AND apn='$APN' AND (mvno_type IS NULL OR mvno_type='') AND (type='default' OR type LIKE 'default,%' OR type LIKE '%,default' OR type LIKE '%,default,%')"

consultar() { movil "content query --uri $URI --where \"$DONDE\" --projection _id:name:roaming_protocol"; }

filas="$(consultar)"
total="$(printf '%s\n' "$filas" | grep -c '^Row: ')"
if [ "$total" -ne 1 ]; then
    fallo 3 "esperaba una sola APN $APN ($NUMERIC) de datos y hay $total; no toco nada. Respuesta del móvil: ${filas:-vacía}"
fi
id="$(printf '%s\n' "$filas" | sed -n 's/^Row: [0-9]* _id=\([0-9][0-9]*\),.*/\1/p')"
nombre="$(printf '%s\n' "$filas" | sed -n 's/.* name=\(.*\), roaming_protocol=.*/\1/p')"
actual="$(printf '%s\n' "$filas" | sed -n 's/.* roaming_protocol=\([A-Z0-9]*\).*/\1/p')"
[ -n "$id" ] && [ -n "$actual" ] || fallo 3 "no entiendo la respuesta del móvil: $filas"

if [ "$actual" = "$PROTOCOLO" ]; then
    detalle "Correcto: la APN «$nombre» ($APN, id $id) ya usa $PROTOCOLO en itinerancia."
    exit 0
fi
if [ "$modo" = "comprobar" ]; then
    echo "Hace falta reparar: la APN «$nombre» ($APN, id $id) usa $actual en itinerancia y debería usar $PROTOCOLO."
    exit 5
fi

movil "content update --uri $URI --where \"_id=$id\" --bind roaming_protocol:s:$PROTOCOLO" >/dev/null
despues="$(consultar | sed -n 's/.* roaming_protocol=\([A-Z0-9]*\).*/\1/p')"
[ "$despues" = "$PROTOCOLO" ] || fallo 4 "el móvil no aplicó el cambio: la APN «$nombre» (id $id) sigue en ${despues:-desconocido}"
decir "Reparada: la APN «$nombre» ($APN, id $id) pasa de $actual a $PROTOCOLO en itinerancia."

# Estado de la conexión de datos de esa APN: «ipv4», «solo-ipv6» o «sin-conexion»
# (por ejemplo, con el móvil en Wi-Fi). Depende del formato de dumpsys; si no
# se reconoce, se trata como «sin-conexion» y no se toca nada más.
conexion() {
    local enlace
    enlace="$(movil dumpsys telephony.registry | grep 'mPreciseDataConnectionStates=' \
        | grep -oE "state: CONNECTED, transport: WWAN[^{]*APN Setting: \[ApnSetting\] [^,]*, [0-9]+, $NUMERIC, $APN,[^{]*default[^{]*link properties: \{InterfaceName: [a-z0-9_]+ LinkAddresses: \[[^]]*\]" \
        | head -1 | sed 's/.*LinkAddresses: //')"
    if [ -z "$enlace" ]; then echo "sin-conexion"
    elif printf '%s' "$enlace" | grep -qE '[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+/'; then echo "ipv4"
    else echo "solo-ipv6"; fi
}
esperar_ipv4() {
    local intentos="$1" estado="sin-conexion"
    while [ "$intentos" -gt 0 ]; do
        estado="$(conexion)"; [ "$estado" = "ipv4" ] && break
        sleep 3; intentos=$((intentos - 1))
    done
    echo "$estado"
}

# Si los datos están conectados ahora mismo sin IPv4, se les da un momento para
# reconectarse solos y, si no lo hacen, se apagan y encienden una vez.
estado="$(conexion)"
if [ "$estado" = "solo-ipv6" ]; then
    estado="$(esperar_ipv4 4)"
    if [ "$estado" != "ipv4" ] && [ "$(movil settings get global mobile_data)" = "1" ]; then
        movil "svc data disable; sleep 3; svc data enable" >/dev/null
        estado="$(esperar_ipv4 8)"
    fi
fi
case "$estado" in
    ipv4) decir "Los datos móviles ya tienen dirección IPv4." ;;
    solo-ipv6) decir "AVISO: la APN está corregida, pero los datos siguen sin IPv4. Apaga y enciende los datos móviles en el teléfono." ;;
    *) detalle "Los datos móviles no están conectados ahora (¿Wi-Fi?); el cambio se aplicará en la próxima conexión." ;;
esac

if [ "$modo" = "auto" ]; then
    osascript -e "display notification \"La APN $APN vuelve a usar $PROTOCOLO en itinerancia.\" with title \"APN del $MODELO reparada\"" >/dev/null 2>&1 || true
fi
exit 0

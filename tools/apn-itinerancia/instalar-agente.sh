#!/bin/bash
# Instala (o quita) el agente de launchd que ejecuta reparar-apn.sh --auto cada
# cinco minutos. El agente solo actúa si el servidor adb ya está en marcha y el
# móvil está conectado; si no, termina sin hacer nada.
#
# El script se copia fuera de Escritorio/Documentos porque macOS no deja a los
# agentes de launchd leer esas carpetas sin un permiso aparte.
#
# Uso:
#   instalar-agente.sh            instala o actualiza
#   instalar-agente.sh --quitar   lo desinstala

set -eu

ETIQUETA="com.alberto.velo.apn-itinerancia"
ORIGEN="$(cd "$(dirname "$0")" && pwd)/reparar-apn.sh"
DESTINO="$HOME/Library/Application Support/velo-apn"
PLIST="$HOME/Library/LaunchAgents/$ETIQUETA.plist"
REGISTRO="$HOME/Library/Logs/velo-apn.log"
DOMINIO="gui/$(id -u)"

launchctl bootout "$DOMINIO/$ETIQUETA" 2>/dev/null || true

if [ "${1:-}" = "--quitar" ]; then
    rm -f "$PLIST" "$DESTINO/reparar-apn.sh"
    rmdir "$DESTINO" 2>/dev/null || true
    echo "Agente quitado. El registro queda en $REGISTRO."
    exit 0
fi
[ -z "${1:-}" ] || { echo "Uso: $(basename "$0") [--quitar]" >&2; exit 1; }

mkdir -p "$DESTINO" "$HOME/Library/LaunchAgents" "$HOME/Library/Logs"
install -m 755 "$ORIGEN" "$DESTINO/reparar-apn.sh"

cat > "$PLIST" <<EOF
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
    <key>Label</key><string>$ETIQUETA</string>
    <key>ProgramArguments</key>
    <array>
        <string>/bin/bash</string>
        <string>$DESTINO/reparar-apn.sh</string>
        <string>--auto</string>
    </array>
    <key>StartInterval</key><integer>300</integer>
    <key>RunAtLoad</key><true/>
    <key>ProcessType</key><string>Background</string>
    <key>StandardOutPath</key><string>$REGISTRO</string>
    <key>StandardErrorPath</key><string>$REGISTRO</string>
</dict>
</plist>
EOF

launchctl bootstrap "$DOMINIO" "$PLIST"
echo "Agente instalado: comprueba la APN cada 5 minutos mientras adb esté en marcha."
echo "Registro: $REGISTRO"
echo "Para quitarlo: $(basename "$0") --quitar"

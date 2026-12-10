#!/bin/bash
# Compila el addon para que funcione con Cosmonautics 26.12.310 (JetpackItem(Properties)) y con 26.12.332 o más nueva
# (JetpackItem(Properties, ResourceLocation)). Uso: bash tools/compat/compilar_compat.sh <carpeta-dependencias-con-la-332> <salida.jar> <version>
set -e
HERE=$(cd "$(dirname "$0")" && pwd)
REPO=$(cd "$HERE/../.." && pwd)
K=${KIT:-/mnt/user-data/outputs/kit-modding-neoforge-1.21.1}
DEPS=$1; OUT=$2; VER=$3
NEW=$(ls "$DEPS"/cosmonautics-*.jar | sort -V | tail -1)
STUB=$(mktemp -d)
CPASM=$(ls /tmp/cp/asm-9.8.jar /tmp/cp/asm-tree-9.8.jar 2>/dev/null | tr '\n' ':')
[ -n "$CPASM" ] || CPASM=$(ls "$K"/libs/asm-9*.jar "$K"/libs/asm-tree-9*.jar | tr '\n' ':')
java -cp "$CPASM" "$HERE/PatchJetpackStub.java" "$NEW" "$STUB"
# el stub va primero en el classpath: se usa una copia del script del kit con esa línea cambiada
python3 - "$K/scripts/compilar.sh" "$STUB" "$K" <<'PY'
import sys
src, stub, kit = sys.argv[1:4]
t = open(src).read()
t = t.replace('CP=${CP#:}', 'CP="' + stub + ':${CP#:}"', 1)
t = t.replace('KIT=$(cd "$(dirname "$0")/.." && pwd)', 'KIT=' + kit, 1)
open(stub + "/compilar_stub.sh", "w").write(t)
PY
bash "$STUB/compilar_stub.sh" "$REPO" "$DEPS" "$OUT" "$VER"

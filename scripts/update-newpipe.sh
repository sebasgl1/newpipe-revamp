#!/usr/bin/env bash
# NewPipe Revamp: trae los cambios de una versión nueva de NewPipe.
#
# Uso:   scripts/update-newpipe.sh v0.29.4
#        scripts/update-newpipe.sh v0.29.3 v0.29.4   (versión de origen explícita)
#
# Compara la versión de NewPipe en la que está basado Revamp (archivo UPSTREAM_VERSION)
# con la nueva, y aplica esa diferencia encima del código de Revamp. Lo que choque con
# cambios de Revamp queda marcado como conflicto para resolverlo a mano.
set -euo pipefail

cd "$(git rev-parse --show-toplevel)"

if [ $# -eq 1 ]; then
    FROM="$(tr -d '[:space:]' < UPSTREAM_VERSION)"
    TO="$1"
elif [ $# -eq 2 ]; then
    FROM="$1"
    TO="$2"
else
    echo "Uso: $0 [versión-actual] versión-nueva   (ej.: $0 v0.29.4)" >&2
    exit 1
fi

if [ -n "$(git status --porcelain)" ]; then
    echo "Hay cambios sin guardar: haz commit o stash antes de actualizar." >&2
    exit 1
fi

REPO="https://github.com/TeamNewPipe/NewPipe"
echo "Descargando NewPipe $FROM y $TO…"
git fetch --quiet --depth 1 "$REPO" "refs/tags/$FROM:refs/tags/upstream-$FROM"
git fetch --quiet --depth 1 "$REPO" "refs/tags/$TO:refs/tags/upstream-$TO"

PATCH="$(mktemp -t newpipe-patch.XXXXXX)"
# no se usan en Revamp: notas de versión de F-Droid (fastlane) y la ventana flotante de
# NewPipe (Revamp tiene la suya, RevampFloatingUi)
git diff --binary "upstream-$FROM" "upstream-$TO" -- . ':(exclude)fastlane' \
    ':(exclude)*/PopupPlayerUi.java' ':(exclude)*/PopupPlayerGestureListener.kt' \
    ':(exclude)*/player_popup_close_overlay.xml' > "$PATCH"

echo "Cambios entre $FROM y $TO:"
git apply --stat "$PATCH"

if git apply --3way --index "$PATCH"; then
    echo "$TO" > UPSTREAM_VERSION
    git add UPSTREAM_VERSION
    echo
    echo "Listo: cambios de $TO aplicados sin conflictos. Revisa con 'git diff --cached'"
    echo "y guarda con: git commit -m \"NewPipe $TO\""
else
    echo "$TO" > UPSTREAM_VERSION
    echo
    echo "Se aplicó lo posible; hay conflictos marcados con <<<<<<< en:"
    git diff --name-only --diff-filter=U
    echo "Resuélvelos, luego: git add -A && git commit -m \"NewPipe $TO\""
fi
rm -f "$PATCH"

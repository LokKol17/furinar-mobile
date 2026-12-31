#!/usr/bin/env bash
# foto.sh <tela> <largura> <altura> <escala> <saida>
cd "$(dirname "$0")"
timeout 90 chromium --headless=new --user-data-dir="$PWD/perfil" --no-first-run --disable-extensions --allow-file-access-from-files --hide-scrollbars \
  --force-device-scale-factor=$4 --window-size=$2,$3 --virtual-time-budget=6000 --screenshot="$PWD/$5" "file://$PWD/telas.html#$1" 2>&1 | grep -iE 'written|console' 

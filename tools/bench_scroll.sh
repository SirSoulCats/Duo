#!/usr/bin/env bash
# §13, сценарий 2: janky frames при скролле (задачи/магазины/рецепты).
# Запуск:  tools/bench_scroll.sh [пакет]
#   1) выполняет reset gfxinfo;
#   2) ЖДЁТ Enter — прокрутите список руками ~10 секунд;
#   3) печатает сводку Janky frames.
set -euo pipefail

PKG="${1:-app.duo.home.debug}"

adb shell dumpsys gfxinfo "$PKG" reset >/dev/null
echo "Счётчик сброшен. Прокрутите список (задачи/магазины/рецепты) ~10 секунд,"
read -r -p "затем нажмите Enter… "

adb shell dumpsys gfxinfo "$PKG" | grep -E "Total frames|Janky frames|50th|90th|95th|99th" || true
echo "---"
echo "Сравнивайте процент Janky и перцентили между «до» и «после» на одном устройстве."

#!/usr/bin/env bash
# §13, сценарий 1: холодный старт до первого кадра (аналог замера в macrobenchmark).
# Запуск на устройстве/эмуляторе с подключённым adb:  tools/bench_start.sh [пакет]
# Числа сравнивать «до/после» на ОДНОМ устройстве (§13).
set -euo pipefail

PKG="${1:-app.duo.home.debug}"

# Компонент лаунчера: enabled activity-alias (в манифесте MAIN+LAUNCHER у алиасов).
COMP=$(adb shell cmd package resolve-activity --brief -c android.intent.category.LAUNCHER -a android.intent.action.MAIN "$PKG" | tail -n 1 | tr -d '\r')
if [ -z "$COMP" ] || [ "$COMP" = "No activity found" ]; then
  echo "Не найден лаунчер для $PKG" >&2
  exit 1
fi

echo "Пакет:   $PKG"
echo "Компонент: $COMP"
echo "--- am start -W (ищем TotalTime / TimeToInitialRender) ---"
adb shell am start -W -n "$COMP"

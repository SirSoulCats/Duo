#!/usr/bin/env bash
# Готовит app/google-services.json для сборки.
# В CI конфиг приходит из секрета GOOGLE_SERVICES_JSON_BASE64 (base64 от файла).
# Если секрета нет — берём заглушку: проект соберётся, но Firebase не заработает.
set -euo pipefail

TARGET="app/google-services.json"

if [[ -n "${GOOGLE_SERVICES_JSON_BASE64:-}" ]]; then
  echo "→ Достаём google-services.json из секрета"
  echo "${GOOGLE_SERVICES_JSON_BASE64}" | base64 -d > "${TARGET}"
  echo "→ Готово: $(wc -c < "${TARGET}") байт"
else
  echo "→ Секрет не задан, копируем заглушку (Firebase работать не будет)"
  cp app/google-services.json.example "${TARGET}"
fi

python3 -c "import json,sys; json.load(open('${TARGET}')); print('→ JSON валиден')"

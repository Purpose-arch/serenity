#!/usr/bin/env bash
set -euo pipefail

# Использование:
#   ./ship.sh beta "краткое описание изменений"
#   ./ship.sh patch "краткое описание изменений"
#   ./ship.sh minor "краткое описание изменений"
#   ./ship.sh major "краткое описание изменений"
#   ./ship.sh release "краткое описание изменений" (алиас для patch)

CHANNEL="${1:-}"
MESSAGE="${2:-}"

if [[ -z "$CHANNEL" || -z "$MESSAGE" ]]; then
  echo "Использование: ./ship.sh <beta|patch|minor|major|release> \"<commit message>\""
  exit 1
fi

case "$CHANNEL" in
  beta|patch|minor|major|release) ;;
  *)
    echo "Неизвестный канал: $CHANNEL (ожидается beta, patch, minor, major или release)"
    exit 1
    ;;
esac

if [[ ! -f "app/build.gradle.kts" ]]; then
  echo "Запускайте ./ship.sh из корня репозитория Serenity."
  exit 1
fi

# 1. Читаем текущие versionCode и versionName из app/build.gradle.kts
CUR_CODE=$(grep -E '^\s*versionCode\s*=\s*[0-9]+' app/build.gradle.kts | head -n1 | sed -E 's/[^0-9]*([0-9]+).*/\1/')
CUR_NAME=$(grep -E '^\s*versionName\s*=\s*"[^"]+"' app/build.gradle.kts | head -n1 | sed -E 's/.*"([^"]+)".*/\1/')

if [[ -z "$CUR_CODE" || -z "$CUR_NAME" ]]; then
  echo "Не удалось прочитать versionCode/versionName из app/build.gradle.kts"
  exit 1
fi

NEW_CODE=$((CUR_CODE + 1))

# Разбор базовой версии X.Y.Z и суффикса -beta.N
BASE_VER="${CUR_NAME%%-*}"
IFS='.' read -r MAJOR MINOR PATCH <<< "$BASE_VER"
MAJOR="${MAJOR:-0}"
MINOR="${MINOR:-1}"
PATCH="${PATCH:-0}"

case "$CHANNEL" in
  beta)
    if [[ "$CUR_NAME" == *"-beta."* ]]; then
      BETA_RAW="${CUR_NAME##*-beta.}"
      if [[ "$BETA_RAW" =~ ^[0-9]+$ ]]; then
        NEW_BETA=$((BETA_RAW + 1))
      else
        NEW_BETA=1
      fi
    else
      # After a stable release (e.g. v0.2.0 already tagged), start beta on the next minor version (0.3.0-beta.1).
      if git rev-parse "v${MAJOR}.${MINOR}.${PATCH}" >/dev/null 2>&1; then
        MINOR=$((MINOR + 1))
        PATCH=0
      fi
      NEW_BETA=1
    fi
    while git rev-parse "v${MAJOR}.${MINOR}.${PATCH}-beta.${NEW_BETA}" >/dev/null 2>&1; do
      NEW_BETA=$((NEW_BETA + 1))
    done
    NEW_NAME="${MAJOR}.${MINOR}.${PATCH}-beta.${NEW_BETA}"
    ;;
  patch|release)
    if [[ "$CUR_NAME" == *"-beta."* ]]; then
      NEW_NAME="${MAJOR}.${MINOR}.${PATCH}"
    else
      NEW_NAME="${MAJOR}.${MINOR}.$((PATCH + 1))"
    fi
    ;;
  minor)
    NEW_NAME="${MAJOR}.$((MINOR + 1)).0"
    ;;
  major)
    NEW_NAME="$((MAJOR + 1)).0.0"
    ;;
esac

TAG="v${NEW_NAME}"

# Проверка отсутствия конфликта тега
if git rev-parse "$TAG" >/dev/null 2>&1; then
  echo "Тег $TAG уже существует!"
  exit 1
fi

# 2. Обновляем versionCode и versionName с откатом при ошибке
GRADLE_BAK=$(mktemp)
cp app/build.gradle.kts "$GRADLE_BAK"
COMMITTED=0
cleanup() {
  if [[ "$COMMITTED" -eq 0 && -f "$GRADLE_BAK" ]]; then
    cp "$GRADLE_BAK" app/build.gradle.kts
    echo "Откат версии в app/build.gradle.kts выполнен."
  fi
  rm -f "$GRADLE_BAK"
}
trap cleanup EXIT

perl -i -pe "s/^(\s*versionCode\s*=\s*)\d+/\${1}${NEW_CODE}/" app/build.gradle.kts
perl -i -pe "s/^(\s*versionName\s*=\s*\")[^\"]+(\")/\${1}${NEW_NAME}\${2}/" app/build.gradle.kts

echo "Версия обновлена: ${CUR_NAME} (${CUR_CODE}) -> ${NEW_NAME} (${NEW_CODE})"

# 3. Проверка лимита 800 строк до коммита
BAD=$(find app/src -name '*.kt' -exec wc -l {} + | awk '$1 >= 800 && $2 != "total" {print}')
if [[ -n "$BAD" ]]; then
  echo "Ошибка: найдены Kotlin-файлы >= 800 строк:"
  echo "$BAD"
  exit 1
fi

# 3.1. Проверка, что секреты и кэш сборки не попали в индекс git (включая новые неотслеживаемые файлы)
TRACKED_KS=$(git ls-files '*.jks' '*.keystore' 'keystore.properties' '*.b64' 'app/.cxx' 'app/.cxx/*' '.cxx' '.cxx/*' 'dist/*' '*.apk')
UNTRACKED_KS=$(git ls-files --others --exclude-standard '*.jks' '*.keystore' 'keystore.properties' '*.b64' 'app/.cxx' 'app/.cxx/*' '.cxx' '.cxx/*' 'dist/*' '*.apk')
if [[ -n "$TRACKED_KS" || -n "$UNTRACKED_KS" ]]; then
  echo "Ошибка: секретный файл ключей или кэш сборки не должен попадать в git:"
  echo "${TRACKED_KS}"
  echo "${UNTRACKED_KS}"
  exit 1
fi

# 3.2. Обязательный прогон unit-тестов перед релизом
if [[ -z "${JAVA_HOME:-}" && -d "/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home" ]]; then
  export JAVA_HOME="/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home"
fi
echo "Запускаю unit-тесты..."
./gradlew :app:testDebugUnitTest --no-daemon

# 4. Автоматически добавляем все изменения, коммитим, ставим тег и пушим
if [[ -n "$(git status --porcelain)" ]]; then
  echo "Индексирую изменения для коммита..."
  git add -A
  # Повторная проверка индекса после git add -A
  STAGED_KS=$(git diff --cached --name-only -- '*.jks' '*.keystore' 'keystore.properties' '*.b64' 'app/.cxx' 'app/.cxx/*' '.cxx' '.cxx/*' 'dist/*' '*.apk')
  if [[ -n "$STAGED_KS" ]]; then
    git reset --quiet
    echo "Ошибка: в индекс попали запрещённые файлы:"
    echo "$STAGED_KS"
    exit 1
  fi
fi

git commit -m "${MESSAGE} (${TAG})"
COMMITTED=1
git tag -a "$TAG" -m "${TAG}: ${MESSAGE}"

BRANCH=$(git rev-parse --abbrev-ref HEAD)
git push origin "$BRANCH"
git push origin "$TAG"

echo ""
echo "Отправлено: ${TAG} — сборка запущена в GitHub Actions."

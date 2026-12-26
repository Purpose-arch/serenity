#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")/.."
export JAVA_HOME="${JAVA_HOME:-/opt/homebrew/opt/openjdk@17}"

echo "==> 1/3 Running unit tests and lint..."
./gradlew :app:testDebugUnitTest :app:lintDebug --no-daemon

echo "==> 2/3 Staging v0.3.0-beta.13 files (excluding scripts/build_libbox_16kb.sh)..."
git add \
  app/build.gradle.kts \
  app/src/main/java/com/serenity/vpn/MainActivity.kt \
  app/src/main/java/com/serenity/vpn/core/model/Models.kt \
  app/src/main/java/com/serenity/vpn/ui/components/DeepLinkConfirmDialog.kt \
  app/src/main/java/com/serenity/vpn/vpn/privileged/ShizukuHelper.kt \
  app/src/test/java/com/serenity/vpn/vpn/privileged/ShizukuHelperTest.kt \
  scripts/rebuild_libbox_115_16kb.sh \
  app/src/main/java/com/serenity/vpn/data/WebDavClient.kt \
  app/src/main/java/com/serenity/vpn/ui/components/BackupPasswordDialog.kt \
  app/src/main/java/com/serenity/vpn/ui/components/WebDavSyncDialog.kt \
  app/src/main/java/com/serenity/vpn/ui/screens/SettingsConnectionPage.kt \
  app/src/main/java/com/serenity/vpn/ui/screens/SettingsScreen.kt \
  app/src/main/java/com/serenity/vpn/ui/state/BackupController.kt \
  app/src/main/java/com/serenity/vpn/ui/state/GroupController.kt \
  app/src/main/java/com/serenity/vpn/ui/state/SerenityStateHolder.kt \
  app/src/main/java/com/serenity/vpn/ui/state/SerenityVpnLauncher.kt \
  app/src/main/java/com/serenity/vpn/vpn/privileged/RootTproxyController.kt \
  app/src/main/res/values/strings.xml \
  app/src/main/res/values-ru/strings.xml \
  app/src/test/java/com/serenity/vpn/data/WebDavClientTest.kt \
  app/src/test/java/com/serenity/vpn/vpn/privileged/RootTproxyControllerTest.kt \
  app/src/test/java/com/serenity/vpn/core/config/SingBoxConfigGeneratorTest.kt \
  scripts/release_verify_and_push.sh \
  libbox.lock.json \
  .github/workflows/android-ci.yml \
  .github/workflows/sync-libbox-lx.yml

git commit -m "feat(p1,p3,p4,p5): wire AutoMTU/clash_api, decompose state holder, add encrypted backup & WebDAV UI + Root tproxy controller (v0.3.0-beta.13)"
git tag -a v0.3.0-beta.13 -m "v0.3.0-beta.13"

echo "==> 3/3 Pushing branch and tags..."
git push origin feat/p0-roadmap
git push origin v0.3.0-beta.11 v0.3.0-beta.12 v0.3.0-beta.13
echo "DONE: v0.3.0-beta.13 verified, committed, tagged, and pushed!"

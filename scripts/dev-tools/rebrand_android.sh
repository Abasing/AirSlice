#!/usr/bin/env bash
# Rebrand the Android app + web client: com.anasdev.fluxlink -> com.anasdev.airslice
set -euo pipefail
cd "${AIRSLICE_REPO:-/home/z/my-project/AirSlice}"

# 1. Move the Kotlin package directories to the AirSlice package (idempotent)
if [ -d app/src/main/java/com/anasdev/fluxlink ]; then
  git mv app/src/main/java/com/anasdev/fluxlink app/src/main/java/com/anasdev/airslice
fi
if [ -d app/src/test/java/com/anasdev/fluxlink ]; then
  git mv app/src/test/java/com/anasdev/fluxlink app/src/test/java/com/anasdev/airslice
fi
if [ -d app/src/androidTest/java/com/anasdev/fluxlink ]; then
  git mv app/src/androidTest/java/com/anasdev/fluxlink app/src/androidTest/java/com/anasdev/airslice
fi

# 2. Rename the Application class file (idempotent)
if [ -f app/src/main/java/com/anasdev/airslice/di/FluxLinkApplication.kt ]; then
  git mv app/src/main/java/com/anasdev/airslice/di/FluxLinkApplication.kt \
         app/src/main/java/com/anasdev/airslice/di/AirSliceApplication.kt
fi

# 3. Rewrite every FluxLink identifier in tracked Android/web text files.
#    Specific patterns first, then the generic ones.
files=$(git grep -il fluxlink -- app settings.gradle.kts | grep -E '\.(kt|kts|xml|js|html|css|keep|pro|md|toml)$' || true)
echo "Rewriting files:"
echo "$files"
for f in $files; do
  sed -i \
    -e 's/com\.anasdev\.fluxlink/com.anasdev.airslice/g' \
    -e 's#com/anasdev/fluxlink#com/anasdev/airslice#g' \
    -e 's/FluxLinkApplication/AirSliceApplication/g' \
    -e 's/FluxLink/AirSlice/g' \
    -e 's/FLUXLINK/AIRSLICE/g' \
    -e 's/fluxlink/airslice/g' \
    "$f"
done

# 4. Prove the rebrand is complete
left=$(git grep -il fluxlink -- app settings.gradle.kts | wc -l)
echo "Files still mentioning fluxlink under app/: $left"
if [ "$left" -ne 0 ]; then
  git grep -il fluxlink -- app settings.gradle.kts
  exit 1
fi
echo "Android + web rebrand complete."

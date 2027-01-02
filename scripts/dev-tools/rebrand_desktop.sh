#!/usr/bin/env bash
# Rebrand the desktop crate + installer + Windows workflow: FluxLink -> AirSlice
# and bump the desktop version 0.1.1 -> 0.1.2 so CI publishes
# "AirSlice for Windows 0.1.2" with AirSlice-Setup.exe / AirSlice-Windows.zip.
set -euo pipefail
cd "${AIRSLICE_REPO:-/home/z/my-project/AirSlice}"

files=$(git grep -il fluxlink -- desktop .github/workflows/windows_app.yml | grep -E '\.(rs|toml|md|yml|build)$' || true)
echo "Rewriting files:"
echo "$files"
for f in $files; do
  sed -i \
    -e 's/FLUXLINK_PAYLOAD/AIRSLICE_PAYLOAD/g' \
    -e 's/FLUX_PAYLOAD/AIRSLICE_STAGED_PAYLOAD/g' \
    -e 's/FluxLink/AirSlice/g' \
    -e 's/FLUXLINK/AIRSLICE/g' \
    -e 's/fluxlink/airslice/g' \
    "$f"
done

# Version bump for both crates (0.1.1 -> 0.1.2)
sed -i '0,/^version = "0.1.1"$/s//version = "0.1.2"/' desktop/Cargo.toml
sed -i '0,/^version = "0.1.1"$/s//version = "0.1.2"/' desktop/installer/Cargo.toml

# Verify nothing is left and the versions moved
left=$(git grep -il fluxlink -- desktop .github/workflows/windows_app.yml | wc -l)
echo "Files still mentioning fluxlink: $left"
if [ "$left" -ne 0 ]; then
  git grep -in fluxlink -- desktop .github/workflows/windows_app.yml
  exit 1
fi
grep -n '^version' desktop/Cargo.toml desktop/installer/Cargo.toml
echo "Desktop + CI rebrand complete."

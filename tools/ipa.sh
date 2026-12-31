#!/bin/bash
# Construit dist/Monivie-iOS.ipa, sans compte Apple dedans. Les droits (Santé, trousseau partagé avec le widget) sont inscrits par une
# signature vide, dite « ad hoc » : l'outil qui signera (Mac Wi-Fi Signer…) sait ainsi quoi demander à Apple.
set -euo pipefail
cd "$(dirname "$0")/.."; xcodegen -q; rm -rf dist; mkdir -p dist/Payload
xcodebuild -quiet -project Monivie.xcodeproj -scheme Monivie -configuration Release -destination 'generic/platform=iOS' -derivedDataPath build CODE_SIGNING_ALLOWED=NO DEVELOPMENT_TEAM= build
cp -R build/Build/Products/Release-iphoneos/Monivie.app dist/Payload/
A=dist/Payload/Monivie.app; W=$A/PlugIns/MonivieWidget.appex; T="$(mktemp -d)"; trap 'rm -rf "$T"' EXIT
rm -rf "$A/embedded.mobileprovision" "$W/embedded.mobileprovision"
strip -S -x "$A/Monivie" "$W/MonivieWidget"
sed 's/\$(AppIdentifierPrefix)//' Widget/Widget.entitlements > "$T/w.plist"
codesign --force --sign - --entitlements "$T/w.plist" "$W"
codesign --force --sign - --entitlements Monivie/Monivie.entitlements "$A"
if codesign -dvv "$A" 2>&1 | grep -E '^(Authority|TeamIdentifier=[^n])'; then echo "✗ Une identité est restée dans la signature."; exit 1; fi
if grep -raqE "/Users/[A-Za-z]+" "$A"; then echo "✗ Un chemin personnel est resté dans l'app."; exit 1; fi
(cd dist && zip -qry Monivie-iOS.ipa Payload && rm -rf Payload); ls -lh dist

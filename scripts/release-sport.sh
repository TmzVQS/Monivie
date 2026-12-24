#!/usr/bin/env bash
# Publie une nouvelle version de Moni-sport sur GitHub Releases (dépôt TmzVQS/Moni-sport).
#
#   scripts/release-sport.sh 1.0.1 "Notes de version (facultatif)"
#
# - compile et signe l'APK localement (la clé ne quitte jamais cette machine) ;
# - met à jour monisportVersion dans gradle.properties, committe et crée le tag sport-v<version> ici ;
# - pousse, puis crée la release v<version> avec l'APK dans TmzVQS/Moni-sport (là où Moni-sport cherche ses mises à jour).
set -euo pipefail

VERSION="${1:-}"
NOTES="${2:-}"
if [[ ! "$VERSION" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
  echo "Usage : $0 <version x.y.z> [notes]" >&2
  exit 1
fi

cd "$(dirname "$0")/.."

[[ -f keystore.properties ]] || { echo "keystore.properties manquant : impossible de signer." >&2; exit 1; }
[[ -z "$(git status --porcelain)" ]] || { echo "Des modifications ne sont pas commitées." >&2; exit 1; }
git rev-parse "sport-v$VERSION" >/dev/null 2>&1 && { echo "Le tag sport-v$VERSION existe déjà." >&2; exit 1; }

# Identité git « noreply » uniquement
EMAIL="$(git config user.email)"
[[ "$EMAIL" == *@users.noreply.github.com ]] || { echo "user.email n'est pas une adresse noreply : $EMAIL" >&2; exit 1; }

# JDK 21 (Homebrew) si JAVA_HOME n'est pas défini
if [[ -z "${JAVA_HOME:-}" && -d /opt/homebrew/opt/openjdk@21 ]]; then
  export JAVA_HOME=/opt/homebrew/opt/openjdk@21
  export PATH="$JAVA_HOME/bin:$PATH"
fi

# Portable macOS / Linux (sed -i diffère entre BSD et GNU)
sed -E "s/^monisportVersion=.*/monisportVersion=$VERSION/" gradle.properties > gradle.properties.tmp && mv gradle.properties.tmp gradle.properties

./gradlew --quiet clean :app:assembleSportRelease -PabiSplits=true

mkdir -p release
rm -f release/Moni-sport-*.apk
OUT=app/build/outputs/apk/sport/release
# L'universel (tous les téléphones) et un APK par architecture, plus léger : la mise à jour intégrée prend celui du téléphone
cp "$OUT/app-sport-universal-release.apk" "release/Moni-sport-$VERSION.apk"
for ABI in arm64-v8a armeabi-v7a x86_64; do
  cp "$OUT/app-sport-$ABI-release.apk" "release/Moni-sport-$VERSION-$ABI.apk"
done

if ! git diff --quiet gradle.properties; then
  git add gradle.properties
  git commit --quiet -m "Moni-sport $VERSION"
fi
git tag -a "sport-v$VERSION" -m "Moni-sport $VERSION"

# Dernière vérification avant de publier : seuls des e-mails noreply
if git log --format='%ae%n%ce' | grep -vq '@users.noreply.github.com'; then
  echo "Un commit contient une adresse non-noreply : publication annulée." >&2
  exit 1
fi

git push --quiet origin HEAD "sport-v$VERSION"
gh release create "v$VERSION" release/Moni-sport-$VERSION*.apk \
  --repo TmzVQS/Moni-sport \
  --title "Moni-sport $VERSION" \
  --notes "${NOTES:-Moni-sport $VERSION}"

echo "Moni-sport v$VERSION publiée."

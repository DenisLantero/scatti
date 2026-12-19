#!/usr/bin/env bash
# Build and sign locally. Publishing is a separate, explicit operation.
set -euo pipefail

cd "$(dirname "$0")/.."
: "${ANDROID_HOME:?Impostare ANDROID_HOME}"
: "${SCATTI_KEYSTORE:?Indicare il percorso del keystore privato}"
: "${SCATTI_PASSWORD_FILE:?Indicare il file locale della password}"
: "${SCATTI_ALIAS:=scatti}"
for file in "$SCATTI_KEYSTORE" "$SCATTI_PASSWORD_FILE"; do
    test -r "$file" || { echo "File di firma non leggibile" >&2; exit 1; }
    case "$(realpath "$file")" in
        "$PWD"/*) echo "Conservare i file di firma fuori dalla repository" >&2; exit 1 ;;
    esac
done

tools="$ANDROID_HOME/build-tools/35.0.0"
./gradlew --console=plain :core:test :app:testDebugUnitTest :app:lintDebug :app:assembleRelease
unsigned=app/build/outputs/apk/release/app-release-unsigned.apk
badging="$("$tools/aapt" dump badging "$unsigned")"
version="$(sed -n "s/^package: .*versionName='\([^']*\)'.*/\1/p" <<< "$badging")"
[[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]
[[ "$badging" == *"package: name='it.scatti.android'"* ]]
[[ "$badging" != *"application-debuggable"* ]]

mkdir -p build/release
name="Scatti-$version.apk"
signed="build/release/$name"
"$tools/zipalign" -c -P 16 4 "$unsigned"
"$tools/apksigner" sign --ks "$SCATTI_KEYSTORE" --ks-key-alias "$SCATTI_ALIAS" \
    --ks-pass "file:$SCATTI_PASSWORD_FILE" --key-pass "file:$SCATTI_PASSWORD_FILE" \
    --v4-signing-enabled false --out "$signed" "$unsigned"
"$tools/apksigner" verify --verbose --print-certs "$signed"
"$tools/zipalign" -c -P 16 4 "$signed"
(cd build/release && sha256sum "$name" > "$name.sha256" && sha256sum --check "$name.sha256")
echo "APK firmato in $signed"

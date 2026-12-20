#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
: "${ANDROID_HOME:?Set ANDROID_HOME to the Android SDK directory}"
test "$(uname -sm)" = "Darwin arm64"

identity=-
if [[ -n "${AGENT_DOCS_MAC_SIGN_IDENTITY+x}" ]]; then
    identity="$AGENT_DOCS_MAC_SIGN_IDENTITY"
    if [[ "$identity" == "-" || -z "${identity//[[:space:]]/}" ]]; then
        echo "설치된 macOS 코드 서명 신원을 지정하거나 환경변수를 해제하세요." >&2
        exit 1
    fi
fi

./gradlew checkArchitecture desktopTest testAndroidHostTest :androidApp:testDebugUnitTest :desktopApp:test :androidApp:assembleDebug :desktopApp:createDistributable
apk="$PWD/androidApp/build/outputs/apk/debug/androidApp-debug.apk"
tools="$ANDROID_HOME/build-tools/36.0.0"
"$tools/apksigner" verify --verbose --print-certs "$apk"
"$tools/zipalign" -c -P 16 4 "$apk"

output="$PWD/desktopApp/build/compose/binaries/main"
app="$output/app/Agent Docs.app"
dmg="$output/dmg/Agent Docs-arm64.dmg"
icon=$(plutil -extract CFBundleIconFile raw "$app/Contents/Info.plist")
cmp desktopApp/src/main/icons/AgentDocs.icns "$app/Contents/Resources/$icon"
lipo -verify_arch arm64 "$app/Contents/MacOS/Agent Docs"
lipo -verify_arch arm64 "$app/Contents/runtime/Contents/Home/lib/server/libjvm.dylib"
codesign --force --deep --sign "$identity" "$app"
codesign --verify --deep --strict "$app"

mkdir -p "$output/dmg"
stage=$(mktemp -d)
trap 'rm -rf "$stage"' EXIT
ditto "$app" "$stage/Agent Docs.app"
ln -s /Applications "$stage/Applications"
hdiutil create -ov -format UDZO -volname "Agent Docs" -srcfolder "$stage" "$dmg"
hdiutil verify "$dmg"
codesign --force --sign "$identity" "$dmg"
codesign --verify --strict "$dmg"
shasum -a 256 "$apk" "$dmg"

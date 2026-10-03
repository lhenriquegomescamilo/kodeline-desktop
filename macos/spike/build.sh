#!/usr/bin/env bash
# Fase 0 (prova): compila a app SwiftUI com swiftc e monta macos/build/KodelineSpike.app com o
# KodelineKit.framework (Kotlin/Native) dentro. Sem Xcode project ainda: isso fica para a Fase 4.
set -euo pipefail
cd "$(dirname "$0")/../.."
./gradlew -q :apple:linkReleaseFrameworkMacosArm64
FRAMEWORKS=apple/build/bin/macosArm64/releaseFramework
APP=macos/build/KodelineSpike.app
rm -rf "$APP" && mkdir -p "$APP/Contents/MacOS" "$APP/Contents/Frameworks"
swiftc -O -parse-as-library -target arm64-apple-macos14.0 \
  -F "$FRAMEWORKS" -framework KodelineKit \
  -Xlinker -rpath -Xlinker @executable_path/../Frameworks \
  macos/spike/*.swift -o "$APP/Contents/MacOS/KodelineSpike"
cp -R "$FRAMEWORKS/KodelineKit.framework" "$APP/Contents/Frameworks/"
cat >"$APP/Contents/Info.plist" <<PLIST
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0"><dict>
  <key>CFBundleIdentifier</key><string>io.kodeline.spike</string>
  <key>CFBundleName</key><string>KodelineSpike</string>
  <key>CFBundleExecutable</key><string>KodelineSpike</string>
  <key>CFBundlePackageType</key><string>APPL</string>
  <key>CFBundleShortVersionString</key><string>0.0.0</string>
  <key>LSMinimumSystemVersion</key><string>14.0</string>
  <key>NSPrincipalClass</key><string>NSApplication</string>
</dict></plist>
PLIST
codesign --force --deep -s - "$APP"
echo "$APP"

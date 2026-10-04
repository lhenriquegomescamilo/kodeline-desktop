#!/bin/sh
# Builds Kodeline.app for macOS 14+ on Apple silicon: KodelineKit.framework (Gradle, :apple: the
# composition root and the Compose window, natively) and the small Swift host (swiftc: menu,
# CryptoKit, --check-updates), bundled with the icon and signed ad hoc. No Xcode project.
#   macos/build.sh                       development build: debug framework, never updates itself
#   macos/build.sh --release 2.0.0       release build: release framework, production server,
#                                        replaces itself when a new version is published, and
#                                        macos/build/Kodeline-2.0.0.dmg (KODELINE_PROFILE=dev for a
#                                        build that lets Ajustes point at another server)
# Out: macos/build/Kodeline.app
set -eu
cd "$(dirname "$0")/.."

config=debug version=0.0.0 profile=dev updates=false
if [ "${1:-}" = "--release" ]; then
  config=release version=${2:?version X.Y.Z} profile=${KODELINE_PROFILE:-prod} updates=true
fi
Config=$(printf '%s' "$config" | awk '{ print toupper(substr($0, 1, 1)) substr($0, 2) }')

./gradlew -q ":apple:link${Config}FrameworkMacosArm64"
framework="apple/build/bin/macosArm64/${config}Framework/KodelineKit.framework"

app=macos/build/Kodeline.app
rm -rf "$app"
mkdir -p "$app/Contents/MacOS" "$app/Contents/Frameworks" "$app/Contents/Resources"
cp -R "$framework" "$app/Contents/Frameworks/"
cp app/icons/kodeline.icns "$app/Contents/Resources/Kodeline.icns"

optimise=-Onone
[ "$config" = release ] && optimise=-O
swiftc $optimise -target arm64-apple-macos14.0 \
  -F "$(dirname "$framework")" -framework KodelineKit \
  -Xlinker -rpath -Xlinker @executable_path/../Frameworks \
  macos/Kodeline/*.swift -o "$app/Contents/MacOS/Kodeline"

# The JVM app's bundle id and executable name: the LaunchAgent it registered keeps working and the
# auto-update installs this app over it.
cat > "$app/Contents/Info.plist" <<PLIST
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
  <key>CFBundleIdentifier</key><string>io.kodeline.app</string>
  <key>CFBundleName</key><string>Kodeline</string>
  <key>CFBundleDisplayName</key><string>Kodeline</string>
  <key>CFBundleExecutable</key><string>Kodeline</string>
  <key>CFBundleIconFile</key><string>Kodeline</string>
  <key>CFBundlePackageType</key><string>APPL</string>
  <key>CFBundleShortVersionString</key><string>$version</string>
  <key>CFBundleVersion</key><string>$version</string>
  <key>LSMinimumSystemVersion</key><string>14.0</string>
  <key>LSApplicationCategoryType</key><string>public.app-category.developer-tools</string>
  <key>NSHighResolutionCapable</key><true/>
  <key>NSPrincipalClass</key><string>NSApplication</string>
  <key>KodelineProfile</key><string>$profile</string>
  <key>KodelineUpdates</key><$updates/>
</dict>
</plist>
PLIST

codesign --force --deep --sign - "$app"
echo "$app ($config, $version, $profile)"

# The installer: the .app at the root, as the 1.x installer's helper looks for it (NativeUpdateInstaller),
# and a link to /Applications to drag it to.
if [ "$config" = release ]; then
  rm -rf macos/build/dmg "macos/build/Kodeline-$version.dmg"
  mkdir -p macos/build/dmg
  cp -R "$app" macos/build/dmg/
  ln -s /Applications macos/build/dmg/Applications
  hdiutil create -quiet -volname Kodeline -srcfolder macos/build/dmg -format UDZO "macos/build/Kodeline-$version.dmg"
  rm -rf macos/build/dmg
  echo "macos/build/Kodeline-$version.dmg"
fi

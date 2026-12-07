#!/usr/bin/env bash
set -euo pipefail

root=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.." && pwd)
arch=$(uname -m)
if [[ $(uname -s) != Linux || $arch != x86_64 ]]; then
    echo "Build this AppImage on x86_64 Linux." >&2
    exit 1
fi

if ! appimagetool=$(command -v "${APPIMAGETOOL:-appimagetool}"); then
    echo "Install appimagetool or set APPIMAGETOOL to its executable path." >&2
    exit 1
fi
appimagetool=$(readlink -f -- "$appimagetool")
appimage_args=(--no-appstream)
if [[ -n ${APPIMAGETOOL_RUNTIME_FILE:-} ]]; then
    appimage_args+=(--runtime-file "$(realpath -e -- "$APPIMAGETOOL_RUNTIME_FILE")")
fi
jlink=${JAVA_HOME:+$JAVA_HOME/bin/}jlink
version=$(sed -n "s/^[[:space:]]*versionName '\([^']*\)'[[:space:]]*$/\1/p" "$root/android/app/build.gradle")
if [[ ! $version =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
    echo "Invalid CryptoQR versionName: $version" >&2
    exit 1
fi

work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
appdir=$work/CryptoQR.AppDir
dist=$root/linux/build/install/cryptoqr
output=$root/linux/build/appimage
name=CryptoQR-Linux-$version.AppImage

bash "$root/android/gradlew" -p "$root/linux" --no-daemon check installDist
install -d "$appdir/usr/lib/cryptoqr" "$appdir/usr/share/cryptoqr" "$output"
install -m755 "$root/linux/packaging/AppRun" "$appdir/AppRun"
install -D -m755 "$dist/libexec/cryptoqr-camera" "$appdir/usr/bin/cryptoqr-camera"
ln -s ../../AppRun "$appdir/usr/bin/cryptoqr"
install -m644 "$root/linux/packaging/org.cryptoqr.CryptoQR.desktop" "$appdir/"
install -m644 "$root/design/CryptoQR-Logo.png" "$appdir/org.cryptoqr.CryptoQR.png"
install -m644 "$dist/lib/"*.jar "$appdir/usr/lib/cryptoqr/"
cp -a "$dist/share/cryptoqr/sources" "$appdir/usr/share/cryptoqr/"
install -m644 "$root/LICENSE" "$appdir/usr/share/cryptoqr/LICENSE"
printf '%s\n' "$version" > "$appdir/usr/share/cryptoqr/version"

# Lanterna listens for terminal resize signals through sun.misc.Signal in jdk.unsupported.
modules=java.desktop,java.logging,java.naming,java.sql,jdk.charsets,jdk.crypto.ec,jdk.localedata,jdk.unsupported
"$jlink" --add-modules "$modules" --include-locales=en,de --strip-debug --no-header-files \
    --no-man-pages --compress=2 --output "$appdir/usr/lib/jre"
(
    cd "$work"
    APPIMAGE_EXTRACT_AND_RUN=1 ARCH="$arch" VERSION="$version" \
        "$appimagetool" "${appimage_args[@]}" "$appdir" "$work/$name"
)
chmod +x "$work/$name"
test "$(APPIMAGE_EXTRACT_AND_RUN=1 "$work/$name" --version)" = "CryptoQR $version"
mv -- "$work/$name" "$output/$name"
(cd "$output" && sha256sum "$name" > "$name.sha256")
printf '%s\n' "$output/$name"

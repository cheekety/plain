#!/usr/bin/env bash
# Builds a signed, installable APK without Gradle/AGP, using:
#   aapt, dalvik-exchange (dx), zipalign, apksigner  (Ubuntu: apt install aapt dalvik-exchange zipalign apksigner)
#   kotlinc (https://github.com/JetBrains/kotlin/releases), a JDK, and an API 35 android.jar.
# Normal route is Android Studio / `./gradlew assembleRelease`; this is a fallback.
set -euo pipefail
cd "$(dirname "$0")"

ANDROID_JAR=${ANDROID_JAR:-$HOME/.android-sdk/platforms/android-35/android.jar}
# Old aapt (v1) cannot read the API 35 resource table; public resource ids are
# stable, so resources are linked against an older platform jar.
AAPT_JAR=${AAPT_JAR:-$ANDROID_JAR}
KOTLINC=${KOTLINC:-kotlinc}
DX=${DX:-dalvik-exchange}
PKG=com.plain.launcher
VERSION_CODE=1
VERSION_NAME=1.0
OUT=build-local
SRC=app/src/main

rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex" "$OUT/stdlib"

echo "> resources"
sed "s#<manifest #<manifest package=\"$PKG\" #" "$SRC/AndroidManifest.xml" > "$OUT/AndroidManifest.xml"
aapt package -f -m -J "$OUT/gen" -M "$OUT/AndroidManifest.xml" -S "$SRC/res" -I "$AAPT_JAR" \
  --min-sdk-version 30 --target-sdk-version 35 \
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" \
  -F "$OUT/resources.apk"

echo "> compile"
javac -nowarn --release 8 -cp "$ANDROID_JAR" -d "$OUT/classes" $(find "$OUT/gen" -name '*.java') 2>&1 | grep -v "^warning" || true
"$KOTLINC" $(find "$SRC/java" -name '*.kt') -cp "$ANDROID_JAR:$OUT/classes" -d "$OUT/classes" \
  -jvm-target 1.8 -Xlambdas=class -Xsam-conversions=class -no-reflect -no-jdk -nowarn

echo "> desugar"
# The Kotlin stdlib contains Java 8 lambdas (invokedynamic + LambdaMetafactory), which
# Android's runtime cannot execute and old dx cannot convert. Retrolambda rewrites them
# into plain classes. (Gradle builds use D8, which does this on its own.)
#   RETROLAMBDA: https://repo1.maven.org/maven2/net/orfjackal/retrolambda/retrolambda/2.5.7/
#   JAVA8: a Java 8 runtime (Ubuntu: openjdk-8-jdk-headless)
RETROLAMBDA=${RETROLAMBDA:-retrolambda.jar}
JAVA8=${JAVA8:-/usr/lib/jvm/java-8-openjdk-amd64/bin/java}
STDLIB=$(dirname "$(readlink -f "$(command -v "$KOTLINC")")")/../lib/kotlin-stdlib.jar
mkdir -p "$OUT/desugar-in" "$OUT/desugared"
(cd "$OUT/stdlib" && unzip -q -o "$STDLIB" 'kotlin/*' -x '*/module-info.class')
cp -r "$OUT/classes/." "$OUT/stdlib/." "$OUT/desugar-in/"
env -u _JAVA_OPTIONS "$JAVA8" \
  -Dretrolambda.inputDir="$OUT/desugar-in" -Dretrolambda.outputDir="$OUT/desugared" \
  -Dretrolambda.classpath="$OUT/desugar-in:$ANDROID_JAR" -Dretrolambda.defaultMethods=true \
  -Dretrolambda.quiet=true -javaagent:"$RETROLAMBDA" -jar "$RETROLAMBDA"
if grep -rlq 'java/lang/invoke' "$OUT/desugared"; then
  echo "ERROR: invokedynamic left after desugaring:"; grep -rl 'java/lang/invoke' "$OUT/desugared"; exit 1
fi

echo "> dex"
# No --min-sdk-version on purpose: dx then refuses anything Android can't run
# (invoke-custom, invoke-polymorphic, default interface methods) instead of emitting it.
"$DX" --dex --output="$OUT/dex/classes.dex" "$OUT/desugared"

echo "> package"
cp "$OUT/resources.apk" "$OUT/unsigned.apk"
(cd "$OUT/dex" && zip -q -j ../unsigned.apk classes.dex)
zipalign -f -p 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

KEYSTORE=${KEYSTORE:-plain-debug.keystore}
if [ ! -f "$KEYSTORE" ]; then
  keytool -genkeypair -keystore "$KEYSTORE" -storepass android -keypass android -alias plain \
    -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Plain Launcher" >/dev/null 2>&1
fi
apksigner sign --ks "$KEYSTORE" --ks-pass pass:android --key-pass pass:android \
  --min-sdk-version 30 --out "$OUT/plain-launcher.apk" "$OUT/aligned.apk"
apksigner verify "$OUT/plain-launcher.apk"
ls -la "$OUT/plain-launcher.apk"

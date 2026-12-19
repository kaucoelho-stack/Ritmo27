#!/bin/bash
set -eu
cd "$(dirname "$0")/../.."
sdk="${ANDROID_HOME:?}"
jar="$sdk/platforms/android-35/android.jar"
bt="$sdk/build-tools/35.0.0"
out=$(mktemp -d)
mkdir -p "$out/classes" "$out/assets" "$out/res/drawable"
sed 's/<manifest /<manifest package="br.ritmo.app.mobile" android:versionCode="6" android:versionName="3.2" /;s/<application /<uses-sdk android:minSdkVersion="34" android:targetSdkVersion="34"\/><application android:enableOnBackInvokedCallback="true" android:icon="@drawable\/mark" /;s/\.Privacy/.Main$Policy/;s/android:name="\.Main/android:name="br.ritmo.app.Main/g;s/Ritmo 27 Beta/Ritmo 27/' android/src/main/AndroidManifest.xml >"$out/AndroidManifest.xml"
echo '<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="84dp" android:height="84dp" android:viewportWidth="100" android:viewportHeight="100"><path android:fillColor="#b7a5ff" android:pathData="M0,0H100V100H0Z"/><path android:fillColor="#201943" android:pathData="M15,70L43,22H60L32,70ZM40,70L68,22H85L65,56H80L70,73Z"/></vector>' >"$out/res/drawable/mark.xml"
cp android/standalone/dashboard.html "$out/assets/index.html"
javac --release 17 -cp "$jar" -d "$out/classes" android/standalone/Main.java
"$bt/d8" --lib "$jar" --min-api 34 --output "$out" $(find "$out/classes" -name '*.class')
"$bt/aapt2" compile --dir "$out/res" -o "$out/res.zip"
"$bt/aapt2" link -o "$out/base.apk" -I "$jar" --manifest "$out/AndroidManifest.xml" -A "$out/assets" "$out/res.zip"
(cd "$out"; jar uf base.apk classes.dex)
"$bt/zipalign" -f 4 "$out/base.apk" "$out/aligned.apk"
if [ "${1:-}" = "--check" ]; then
  "$bt/aapt" dump badging "$out/aligned.apk" | grep -F "package: name='br.ritmo.app.mobile' versionCode='6'"
  exit 0
fi
key="${RITMO_KEY:?Existing signing key required}"
test -f "$key"
"$bt/apksigner" sign --ks "$key" --ks-pass pass:android --out "$out/signed.apk" "$out/aligned.apk"
"$bt/apksigner" verify --print-certs "$out/signed.apk" | grep -F 'certificate SHA-256 digest: b71f03f65f8453861fa4c237d96d7cfa31f52daa911ccd638c87876c6355f013'
cp "$out/signed.apk" Ritmo27-3.2.apk

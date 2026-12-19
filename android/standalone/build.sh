#!/bin/bash
set -eu
cd "$(dirname "$0")/../.."
sdk="${ANDROID_HOME:?}"
jar="$sdk/platforms/android-35/android.jar"
bt="$sdk/build-tools/35.0.0"
out=$(mktemp -d)
mkdir -p "$out/classes" "$out/assets" "$out/res/drawable"
sed 's/<manifest /<manifest package="br.ritmo.app.mobile" android:versionCode="3" android:versionName="2.1-beta" /;s/<application /<uses-sdk android:minSdkVersion="34" android:targetSdkVersion="34"\/><application android:enableOnBackInvokedCallback="true" android:icon="@drawable\/mark" /;s/\.Privacy/.Main$Policy/;s/android:name="\.Main/android:name="br.ritmo.app.Main/g;s/Ritmo 27 Beta/Ritmo 27 • 2.1/' android/src/main/AndroidManifest.xml >"$out/AndroidManifest.xml"
echo '<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="84dp" android:height="84dp" android:viewportWidth="100" android:viewportHeight="100"><path android:fillColor="#c4ff57" android:pathData="M0,0H100V100H0Z"/><path android:fillColor="#121612" android:pathData="M15,70L43,22H60L32,70ZM40,70L68,22H85L65,56H80L70,73Z"/></vector>' >"$out/res/drawable/mark.xml"
sed 's|</script></html>|</script><script src="native.js"></script></html>|;s/if(.*serviceWorker.*in navigator)/if(false)/;s/<link rel=manifest href=manifest.webmanifest>//' index.html >"$out/assets/index.html"
cp icon.svg android/src/main/assets/native.js "$out/assets/"
javac --release 17 -cp "$jar" -d "$out/classes" android/standalone/Main.java
"$bt/d8" --lib "$jar" --min-api 34 --output "$out" $(find "$out/classes" -name '*.class')
"$bt/aapt2" compile --dir "$out/res" -o "$out/res.zip"
"$bt/aapt2" link -o "$out/base.apk" -I "$jar" --manifest "$out/AndroidManifest.xml" -A "$out/assets" "$out/res.zip"
(cd "$out"; jar uf base.apk classes.dex)
"$bt/zipalign" -f 4 "$out/base.apk" "$out/aligned.apk"
key="${RITMO_KEY:-$out/key.jks}"
if [ ! -f "$key" ]; then keytool -genkeypair -keystore "$key" -alias ritmo -storepass android -keypass android -dname CN=RitmoBeta -keyalg RSA -validity 3650; fi
"$bt/apksigner" sign --ks "$key" --ks-pass pass:android --out Ritmo27-2.1.apk "$out/aligned.apk"
"$bt/apksigner" verify --verbose Ritmo27-2.1.apk

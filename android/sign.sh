#!/usr/bin/env bash
# Signs the release build with your key, ready to upload. Asks for the key's password and never stores it.
#   ./gradlew assembleRelease -PapiUrl=https://... && bash sign.sh
# The first time it makes the key, outside the repository. Android accepts updates only from the same key,
# so losing the file or its password means users must uninstall to get the next version.
set -euo pipefail
cd "$(dirname "$0")"
key=${SIGN_KEY:-../../keys/meen-release.jks}
sdk=${ANDROID_HOME:-${LOCALAPPDATA:-$HOME}/Android/Sdk}
signer=$(ls -d "${sdk//\\//}"/build-tools/36.*/lib/apksigner.jar | tail -1)
version=$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' app/build.gradle.kts)
built=app/build/outputs/apk/release/app-release-unsigned.apk
out=app/build/outputs/meen-$version.apk
[ -f "$built" ] || { echo "ابني نسخة النشر الأول: ./gradlew assembleRelease -PapiUrl=https://..." >&2; exit 1; }

if [ ! -f "$key" ]; then
  echo "أول مرة: اختار كلمة سر لمفتاح التوقيع واحفظها (الكتابة مش بتظهر)."
  mkdir -p "$(dirname "$key")"
  keytool -genkeypair -keystore "$key" -alias meen -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Darwish Tech, C=EG"
fi
echo "كلمة سر المفتاح، عشان نوقّع النسخة $version:"
java -jar "$signer" sign --ks "$key" --ks-key-alias meen --out "$out" "$built"
java -jar "$signer" verify "$out"
echo "التطبيق جاهز: android/$out"
echo "احفظ نسخة من $(cd "$(dirname "$key")" && pwd)/$(basename "$key") في مكان آمن."

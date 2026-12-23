#!/bin/sh
set -e

echo "Applying Wisteria v1.4 update..."

if [ -d "/tmp/w14/WisteriaLauncher" ]; then
  SRC="/tmp/w14/WisteriaLauncher"
elif [ -d "./WisteriaLauncher" ]; then
  SRC="./WisteriaLauncher"
else
  echo "ERROR: Extract WisteriaLauncher-Android-v1.4.zip first."
  exit 1
fi

for f in app/build.gradle.kts app/proguard-rules.pro app/src/main/AndroidManifest.xml          app/src/main/kotlin/com/sam/wisteria/MainActivity.kt          app/src/main/assets/wisteria_launcher.html          app/src/main/assets/sounds/wisteria_bgm.wav          README.md u.sh; do
  if [ -f "$SRC/$f" ]; then
    mkdir -p "$(dirname "$f")"
    cp "$SRC/$f" "$f"
  fi
done

if [ -d "$SRC/app/src/main/assets/art" ]; then
  mkdir -p app/src/main/assets/art
  cp -r "$SRC/app/src/main/assets/art/." app/src/main/assets/art/
fi

chmod +x u.sh 2>/dev/null || true
rm -f ./*.zip 2>/dev/null || true
git add -A
git commit -m "v1.4" || echo "No new changes to commit."
git push
echo "Done! Check GitHub Actions for Wisteria-debug APK."

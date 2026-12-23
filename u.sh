#!/bin/sh
set -e

echo "Applying Wisteria v1.3 update..."

# Copy updated files safely without wiping protected Gradle/GitHub directories
if [ -d "/tmp/w13/WisteriaLauncher" ]; then
  SRC="/tmp/w13/WisteriaLauncher"
elif [ -d "./WisteriaLauncher" ]; then
  SRC="./WisteriaLauncher"
else
  echo "ERROR: Extract WisteriaLauncher-Android-v1.3.zip first."
  exit 1
fi

for f in app/build.gradle.kts app/proguard-rules.pro app/src/main/AndroidManifest.xml          app/src/main/kotlin/com/sam/wisteria/MainActivity.kt          app/src/main/assets/wisteria_launcher.html          app/src/main/assets/sounds/wisteria_bgm.wav          README.md u.sh; do
  if [ -f "$SRC/$f" ]; then
    mkdir -p "$(dirname "$f")"
    cp "$SRC/$f" "$f"
  fi
done

chmod +x u.sh 2>/dev/null || true
rm -f ./*.zip 2>/dev/null || true
git add -A
git commit -m "v1.3" || echo "No new changes to commit."
git push
echo "Done! Check GitHub Actions for Wisteria-debug APK."

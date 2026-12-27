#!/data/data/com.termux/files/usr/bin/bash
set -e

echo "=== Setup MulaiNgeClip Studio untuk Termux (Android) ==="
pkg update -y
pkg upgrade -y
pkg install -y nodejs-lts ffmpeg python

echo "=== Menginstal yt-dlp ==="
pip install -U yt-dlp

echo "=== Memeriksa Build Frontend React ==="
if [ ! -f "client/dist/index.html" ]; then
  echo "Folder client/dist belum ada. Menginstal & membuild React frontend..."
  npm --prefix client install
  npm --prefix client run build
else
  echo "Frontend React (client/dist) sudah siap! Melewati proses build."
fi

echo "=== Mengonfigurasi Termux Background Launcher ==="
PROJECT_DIR="$(pwd)"
mkdir -p "$HOME/.termux"
TERMUX_PROPS="$HOME/.termux/termux.properties"
touch "$TERMUX_PROPS"
if grep -qE "^#?\s*allow-external-apps" "$TERMUX_PROPS"; then
  sed -i 's/^#\?\s*allow-external-apps.*/allow-external-apps = true/' "$TERMUX_PROPS"
else
  echo "allow-external-apps = true" >> "$TERMUX_PROPS"
fi

cat > "$HOME/.termux/mulaingeclip-start.sh" <<EOF
#!/data/data/com.termux/files/usr/bin/bash
export HOME="/data/data/com.termux/files/home"
export PATH="/data/data/com.termux/files/usr/bin:\$PATH"
if curl -fsS http://127.0.0.1:3000/api/health >/dev/null 2>&1; then
  exit 0
fi
termux-wake-lock >/dev/null 2>&1 || true
cd "$PROJECT_DIR" || exit 1
exec /data/data/com.termux/files/usr/bin/node server.js > "\$HOME/.termux/mulaingeclip-server.log" 2>&1 < /dev/null
EOF

cat > "$HOME/.termux/mulaingeclip-stop.sh" <<EOF
#!/data/data/com.termux/files/usr/bin/bash
export PATH="/data/data/com.termux/files/usr/bin:\$PATH"
pkill -f "node server.js" >/dev/null 2>&1 || true
termux-wake-unlock >/dev/null 2>&1 || true
EOF

chmod +x "$HOME/.termux/mulaingeclip-start.sh" "$HOME/.termux/mulaingeclip-stop.sh"
termux-reload-settings >/dev/null 2>&1 || true

echo ""
echo "=========================================="
echo "  Setup MulaiNgeClip selesai!"
echo "  Jalankan: npm start"
echo "  Lalu buka browser HP: http://localhost:3000"
echo "=========================================="
echo "Tips: jalankan 'termux-setup-storage' agar fitur Simpan ke Galeri HP aktif."

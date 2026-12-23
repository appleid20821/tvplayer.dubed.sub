#!/usr/bin/env bash
set -euo pipefail

# Native Ubuntu/Debian installer for DubStream IPTV Proxy & Website (Zero GPU)
APP_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

echo "==> Installing system packages (FFmpeg, Python 3, venv)..."
sudo apt-get update
sudo apt-get install -y ffmpeg python3 python3-venv python3-pip

echo "==> Setting up Python virtual environment..."
python3 -m venv "$APP_DIR/.venv"
"$APP_DIR/.venv/bin/pip" install --no-cache-dir --upgrade pip
"$APP_DIR/.venv/bin/pip" install --no-cache-dir -r "$APP_DIR/requirements.txt"

mkdir -p "$APP_DIR/data/hls" "$APP_DIR/data/apk" "$APP_DIR/data/models/voices" "$APP_DIR/bin"

echo "==> Installing standalone Piper local voice binary (optional, falls back to edge-tts)..."
ARCH="$(uname -m)"
if [ "$ARCH" = "x86_64" ]; then
  PIPER_URL="https://github.com/rhasspy/piper/releases/download/2023.11.14-2/piper_linux_x86_64.tar.gz"
elif [ "$ARCH" = "aarch64" ]; then
  PIPER_URL="https://github.com/rhasspy/piper/releases/download/2023.11.14-2/piper_linux_aarch64.tar.gz"
else
  PIPER_URL=""
fi
if [ -n "$PIPER_URL" ] && [ ! -x "$APP_DIR/bin/piper/piper" ]; then
  curl -fsSL "$PIPER_URL" | tar -xz -C "$APP_DIR/bin" || echo "Piper download skipped; edge-tts fallback active."
fi

if [ ! -f "$APP_DIR/.env" ]; then
  cp "$APP_DIR/.env.example" "$APP_DIR/.env"
  echo "==> Created .env with 100% local CPU dubbing (Faster-Whisper + Piper/Edge-TTS) enabled by default (no API key required)."
fi

echo "==> Creating systemd service dubstream.service..."
sudo tee /etc/systemd/system/dubstream.service >/dev/null <<EOF
[Unit]
Description=DubStream IPTV Proxy & Live AI Dubbing Website
After=network.target

[Service]
Type=simple
WorkingDirectory=$APP_DIR
EnvironmentFile=$APP_DIR/.env
ExecStart=$APP_DIR/.venv/bin/uvicorn main:app --host 0.0.0.0 --port 8080
Restart=always
RestartSec=3

[Install]
WantedBy=multi-user.target
EOF

sudo systemctl daemon-reload
sudo systemctl enable --now dubstream.service

echo ""
echo "DubStream is now running on http://YOUR_SERVER_IP:8080"
echo "Open the website in your browser -> 'پنل مدیریت' to set your admin password, import M3U playlists, and upload the Android APK."

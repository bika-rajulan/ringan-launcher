#!/usr/bin/env bash
# Rapikan rekaman azan di suara/asli/ lalu kirim ke Ringan di TV.
# Hening dan volume diurus scripts/rapikan-suara.py. Hanya azan.* dan azan_subuh.* yang dikirim;
# rekaman pengumuman lama tidak dipakai lagi sejak tema Apple TV.
#
# Pakai:
#   ./scripts/kirim-suara.sh
# Set ANDROID_SERIAL=ip:port kalau ada lebih dari satu perangkat di `adb devices`.
set -euo pipefail
cd "$(dirname "$0")/.."

REMOTE_DIR=/sdcard/Android/data/id.ringan.launcher/files/suara

python3 -I scripts/rapikan-suara.py suara/asli suara/siap
shopt -s nullglob
files=(suara/siap/azan*.wav suara/siap/azan*.mp3 suara/siap/azan*.ogg)
if [[ ${#files[@]} -eq 0 ]]; then
  echo "Tidak ada rekaman azan untuk dikirim. Taruh azan.ogg atau azan.mp3 di suara/asli/ dulu." >&2
  exit 1
fi

# Folder di TV dikosongkan dulu, supaya rekaman lama yang tidak dipakai ikut terhapus.
adb shell rm -rf "$REMOTE_DIR"
adb shell mkdir -p "$REMOTE_DIR"
adb push "${files[@]}" "$REMOTE_DIR/" 2>&1 | tail -1
# Tidak perlu restart: Ringan mencari rekaman setiap kali azan akan diputar.
echo "${#files[@]} rekaman azan terkirim ke TV."

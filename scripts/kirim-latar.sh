#!/usr/bin/env bash
# Kirim foto latar layar utama ke Ringan di TV. Foto pribadi tidak ikut masuk repo publik ini
# (lihat .gitignore); di TV disimpan di folder aplikasi sebagai latar.jpg.
#
# Pakai:
#   ./scripts/kirim-latar.sh                # memakai Background.jpeg di folder proyek
#   ./scripts/kirim-latar.sh foto-lain.jpg
#   ./scripts/kirim-latar.sh --hapus        # kembali ke latar gradasi
# Set ANDROID_SERIAL=ip:port kalau ada lebih dari satu perangkat di `adb devices`.
set -euo pipefail
cd "$(dirname "$0")/.."

REMOTE=/sdcard/Android/data/id.ringan.launcher/files/latar.jpg

if [[ ${1:-} == --hapus ]]; then
  adb shell rm -f "$REMOTE"
  adb shell am start -n id.ringan.launcher/.MainActivity >/dev/null
  echo "Foto latar dihapus; Ringan kembali memakai latar gradasi."
  exit 0
fi

FOTO=${1:-Background.jpeg}
if [[ ! -f $FOTO ]]; then
  echo "$FOTO tidak ditemukan." >&2
  exit 1
fi

TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT
# TV 720p tidak butuh foto besar: sisi terpanjang diperkecil sampai 1920 piksel, lalu disimpan sebagai JPEG.
size=$(sips -g pixelWidth -g pixelHeight "$FOTO" | awk '/pixel/ {print $2}' | sort -n | tail -1)
if (( size > 1920 )); then
  sips -s format jpeg -s formatOptions 85 -Z 1920 "$FOTO" --out "$TMP/latar.jpg" >/dev/null
else
  sips -s format jpeg -s formatOptions 85 "$FOTO" --out "$TMP/latar.jpg" >/dev/null
fi

adb shell mkdir -p "$(dirname "$REMOTE")"
adb push "$TMP/latar.jpg" "$REMOTE" >/dev/null
# Ringan memeriksa fotonya setiap kali layar utama dibuka.
adb shell am start -n id.ringan.launcher/.MainActivity >/dev/null
echo "Foto latar terkirim ke TV ($(du -h "$TMP/latar.jpg" | cut -f1 | tr -d ' '))."

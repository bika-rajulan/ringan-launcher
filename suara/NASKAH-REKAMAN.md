# Rekaman suara Ringan

Sejak tema Apple TV, Ringan hanya memutar **azan**. Tidak ada lagi bel, pengumuman bergaya bandara, atau suara TTS.

| File di `suara/asli/` | Dipakai untuk |
| --- | --- |
| `azan.ogg` atau `azan.mp3` | Azan Dzuhur, Ashar, Maghrib, dan Isya (juga Subuh kalau `azan_subuh` tidak ada) |
| `azan_subuh.mp3` atau `azan_subuh.ogg` | Azan Subuh, dengan *ash-shalatu khairum minan naum* |

Sumber dan lisensi rekaman yang dipakai sekarang ada di [asli/SUMBER.md](asli/SUMBER.md).

Untuk mengganti azan, simpan rekaman lain dengan nama di atas, lalu jalankan:

```bash
./scripts/kirim-suara.sh
```

Skrip itu menyamakan volume lewat ffmpeg (`brew install ffmpeg`) dan hanya mengirim rekaman azan ke TV. Coba hasilnya lewat tile **Pengaturan → Uji azan**.

## Rekaman pengumuman lama

File `penumpang-tujuan-…` dan `perhatian-…` di `suara/asli/` adalah rekaman pengumuman dari tema papan bandara. Rekaman itu tidak dipakai lagi dan tidak dikirim ke TV. Boleh dihapus kalau tidak ingin disimpan.

# Ringan: launcher Android TV bergaya Apple TV

Launcher pengganti untuk Android TV dan Google TV dengan tampilan bergaya Apple TV. Bagian atas layar utama menampilkan jam besar, sholat berikutnya, cuaca, serta keberangkatan dan kedatangan Bandara Sultan Hasanuddin (UPG) dalam kartu kaca. Di bawahnya ada tile aplikasi yang membesar saat dipilih. Tidak ada iklan, rekomendasi, atau baris "Untuk Anda".

- **Siapa yang menonton?** Setiap kali TV dinyalakan, Ringan bertanya: **Orang tua** (dengan PIN, bebas sampai TV dimatikan) atau **Anak** (dengan jatah nonton per hari dan jam tidur; setelah habis, lanjut hanya dengan PIN orang tua).
- **Azan** saat masuk waktu sholat, dengan layar penuh ajakan sholat. Jadwal sholat Makassar dihitung offline.
- **Untuk anak:** tiga tile karaoke (anak, lagu daerah, lagu nasional).
- **Internet hanya untuk tiga hal:** cuaca dari [Open-Meteo](https://open-meteo.com) (tanpa API key, paling sering tiap 30 menit), jadwal penerbangan dari [AeroDataBox](https://aerodatabox.com) (paling sering tiap 4 jam), logo maskapai dari CDN Aviasales `pics.avs.io` (sekali unduh per maskapai, lalu disimpan di TV), dan bila diaktifkan, status langsung dari FlightAware (paling sering tiap 15 menit, dengan batas biaya bulanan). Semuanya hanya diambil saat layar utama terlihat. Tidak ada iklan, analitik, atau pelacakan.
- **Ikon cuaca beranimasi** yang digambar langsung tanpa gambar atau library: matahari berputar, bulan dan bintang berkelip, awan bergoyang secepat angin yang sebenarnya, tetes hujan sebanyak intensitas hujan, petir saat badai, salju, dan kabut. Animasi hanya berjalan saat layar utama terlihat, 20 frame per detik.
- **Foto sendiri sebagai latar** (opsional), misalnya foto keluarga, diredupkan supaya tulisan tetap terbaca.
- **Kecil.** APK release sekitar 150 KB, tanpa library tambahan.
- Mendukung Android 5.0 sampai 16.

## Cara pakai

| Tombol remote | Di layar utama | Di Semua aplikasi |
| --- | --- | --- |
| OK | Buka aplikasi | Buka aplikasi |
| Tahan OK, atau Menu | Geser ke kiri/kanan, hapus dari layar utama, info aplikasi. Di tile "Semua aplikasi" dan "Pengaturan": menu Ringan | Tambah/hapus dari layar utama, sembunyikan, info aplikasi, copot |
| Roda gigi di kanan atas | — | Pengaturan orang tua, Pengaturan Android, aplikasi tersembunyi |
| Back / Home | Kembali ke tile pertama | Kembali ke layar utama |

- Tile **Pengaturan** (paling akhir) membuka menu Ringan: ganti penonton, pengaturan orang tua, jadwal sholat, uji azan, semua aplikasi, Pengaturan Android, dan menambahkan lagi tile karaoke yang pernah dihapus.
- Tile **Karaoke Anak**, **Lagu Daerah**, dan **Lagu Nasional** membuka pencarian YouTube masing-masing. Nama dan kata kuncinya diatur di `karaoke` pada `config.json`.
- Tile **Semua aplikasi** membuka grid semua aplikasi. Tambahkan aplikasi ke layar utama dari sana.
- Kalau YouTube menanyakan "Siapa yang menonton?", pilih profil sekali; sesudahnya Karaoke langsung membuka hasil pencarian.

### Foto latar

Layar utama dan pilihan penonton bisa memakai foto sendiri, misalnya foto keluarga. Foto diredupkan supaya jam, kartu, dan tile tetap terbaca, lalu dipotong mengikuti layar 16:9 (bagian tengah foto yang tampil).

```bash
./scripts/kirim-latar.sh foto.jpg
```

- Tanpa nama file, skrip memakai `Background.jpeg` di folder proyek.
- Foto diperkecil (sisi terpanjang paling besar 1920 piksel) dengan `sips` bawaan macOS, lalu disimpan di folder aplikasi di TV sebagai `latar.jpg`.
- Kembali ke latar gradasi: `./scripts/kirim-latar.sh --hapus`.
- Foto pribadi tidak ikut masuk repo publik ini: `Background.*` dan `latar.*` dikecualikan di `.gitignore`, dan fotonya tidak dimasukkan ke APK.

## Build

Butuh JDK 17 atau lebih baru. JDK bawaan Android Studio juga bisa:

```bash
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
./gradlew assembleRelease
```

Hasilnya ada di `app/build/outputs/apk/release/app-release.apk`. APK release ditandatangani dengan kunci debug supaya bisa langsung dipasang ke TV sendiri. Ganti `signingConfig` di `app/build.gradle.kts` kalau mau menyebarkannya.

## Pasang ke TV

1. Di TV, buka **Settings → System → About** lalu klik **Android TV OS build** 7 kali sampai Developer options aktif.
2. Di **Developer options**, nyalakan **USB debugging** atau **Network debugging**.
   Untuk Google TV (Android 12+), pakai **Wireless debugging**: pilih *Pair device with pairing code*, lalu di Mac jalankan `adb pair IP:PORT` dengan kode yang tampil.
3. Jalankan:

   ```bash
   ./scripts/pasang.sh 192.168.1.20
   ```

   Ganti dengan IP TV kamu (tambahkan `:port` kalau memakai Wireless debugging). Skrip ini membangun APK, memasangnya, dan menjadikannya launcher utama.

### Google TV tetap membuka launcher bawaan?

Google TV selalu kembali ke launcher bawaannya saat Home ditekan. Matikan launcher bawaan:

```bash
./scripts/launcher-bawaan.sh matikan
```

Aplikasinya hanya dinonaktifkan, tidak dihapus. Untuk mengembalikan:

```bash
./scripts/launcher-bawaan.sh nyalakan
```

Selama launcher bawaan mati, fitur yang ada di dalamnya ikut hilang: rekomendasi, profil, panel dashboard, dan tombol Notification serta Guide. Factory reset juga mengembalikan semuanya.

### Tombol remote saat launcher bawaan mati

Di TV seperti Xiaomi, tombol **Settings** di remote membuka dashboard Google TV lewat penerima tombol bawaan pabrik. Tanpa launcher Google TV, penerima itu crash. Setelah dua kali crash, sistem memblokirnya, sehingga tombol **Input** dan tombol pintasan aplikasi ikut mati sampai TV direstart. Launcher Google TV juga tidak bisa dinyalakan sebagian: begitu paketnya aktif, ia selalu merebut tombol Home.

Ringan menyediakan layanan aksesibilitas **"Ringan: tombol remote"** yang menangkap tombol itu lebih dulu:

| Tombol | Saat launcher Google TV mati |
| --- | --- |
| Settings | Membuka Setelan Android (dengan PIN kalau anak yang menonton) |
| Notification, Guide, BUTTON_3 | Kembali ke layar utama Ringan |
| Tombol lain (Input, pintasan aplikasi, D-pad, ...) | Tidak disentuh |

Layanan ini tidak membaca isi layar; event jendela hanya diterima dari aplikasi Setelan untuk kunci PIN. Kalau launcher Google TV dinyalakan lagi, semua tombol dilewatkan seperti biasa.

Cara mengaktifkan: **Setelan → Aksesibilitas → (Layanan) Ringan: tombol remote → Aktifkan**, setujui peringatan izinnya, lalu restart TV sekali untuk membersihkan blokir lama. `./scripts/launcher-bawaan.sh matikan` membuka halaman itu otomatis kalau tersedia.

Catatan untuk pengujian: tombol yang disimulasikan dengan `adb shell input keyevent` tidak melewati layanan aksesibilitas, jadi uji dengan tombol fisik remote.

## Fitur keluarga

### Siapa yang menonton?

Setiap kali TV dinyalakan, Ringan menampilkan dua pilihan:

- **Orang tua**: masukkan PIN, lalu bebas tanpa batas sampai TV dimatikan. Setelan Android juga bisa dibuka tanpa PIN lagi.
- **Anak**: jatah nonton per hari dan jam tidur berlaku (lihat di bawah).

Saat TV dimatikan, mode orang tua berakhir, jadi anak tidak bisa meneruskannya. Untuk berganti di tengah jalan, pilih tile **Pengaturan → Ganti penonton**. Di bawah jadwal sholat tampil siapa yang sedang menonton dan sisa waktunya, misalnya *Anak · Sisa nonton 25 menit*.

Pilihan ini hanya muncul kalau sudah ada PIN orang tua. Tanpa PIN, TV bebas dipakai siapa saja.

### Jatah nonton anak dan jam tidur

Aktif kalau sudah ada PIN orang tua, baik dibuat di TV (lihat di bawah) maupun lewat bagian `parental` di `config.json` dengan PIN 4–6 angka:

| Kolom | Arti | Contoh |
| --- | --- | --- |
| `pin` | PIN orang tua | `"2580"` |
| `limitMinutes` | Jatah nonton anak per hari (0 = tanpa batas) | `60` |
| `bedtime`, `wakeup` | Jam tidur dan jam bangun (`""` = tanpa jam tidur) | `"20:30"`, `"06:00"` |
| `unlockMinutes` | Pilihan pertama lama lanjut nonton setelah PIN | `30` |

- Yang dihitung adalah waktu anak menonton: layar menyala dan Ringan tidak tampil, termasuk HDMI dan Setelan. "Hari" anak dimulai pada jam bangun, jadi jatah baru tersedia setiap pagi.
- **5 menit sebelum waktunya habis**, muncul notifikasi kecil di pojok kanan atas: *Waktu nonton hampir habis · Tinggal 5 menit lagi*. Tanpa suara.
- Saat jatah habis atau masuk jam tidur, Ringan mengambil alih layar dengan **Waktu nonton habis** atau **Waktunya tidur**. Anak hanya bisa lanjut kalau orang tua memasukkan PIN (**Lanjutkan dengan PIN**), lalu memilih lamanya: `unlockMinutes`, 1 jam, 2 jam, 4 jam, atau sampai jam bangun. Selama lanjut dengan PIN, waktunya tidak dihitung; setelah itu terkunci lagi. Tombol **Ganti ke Orang tua** langsung berpindah ke mode orang tua.
- Format lama `config.json` (`sessionMinutes`, `dailyMinutes`) masih dibaca: jatah per hari diambil dari `dailyMinutes`, atau `sessionMinutes` kalau `dailyMinutes` 0.
- **Setelan Android dikunci dengan PIN**, kecuali dalam mode orang tua. Dari Setelan, layanan Ringan bisa dimatikan, dan semua kunci ikut lepas. PIN diminta di setiap jalan masuk ke Setelan:
  - tombol Settings di remote;
  - menu "Pengaturan Android";
  - ikon Setelan di Semua aplikasi;
  - "Info aplikasi";
  - jalan lain seperti Asisten Google.

  Kalau Setelan terbuka tanpa PIN, Ringan langsung maju dan meminta PIN. Setelah PIN benar, Setelan bebas dibuka selama 15 menit.
- PIN dimasukkan lewat papan angka seperti di iPhone: pilih angka dengan panah lalu OK, atau langsung tekan tombol angka di remote kalau ada. PIN dicek begitu semua angka terisi; kalau salah, titiknya bergetar dan bisa diulang.
- **Bisa diatur langsung di TV, tanpa laptop:** tile **Pengaturan → Pengaturan orang tua** (atau roda gigi di Semua aplikasi). Jatah nonton, jam tidur, jam bangun, dan lama lanjut diubah dengan roda angka; PIN baru dimasukkan dua kali lewat papan angka. Dalam mode orang tua menu ini langsung terbuka; selain itu PIN diminta. Kalau belum ada PIN, menu ini meminta membuat PIN dulu.
- Nilai yang diubah di TV disimpan di TV dan mengalahkan `config.json`, jadi mengirim ulang `config.json` (misalnya untuk API key) tidak menghapusnya. Pilih **Pakai lagi nilai dari config.json** di menu yang sama untuk membatalkan semua perubahan dari TV.
- Pilihan penonton, penghitung, notifikasi, pengambilalihan layar, dan kunci Setelan dijalankan oleh layanan aksesibilitas "Ringan: tombol remote", jadi layanan itu harus aktif. Untuk mengunci Setelan, layanan ini hanya diberi tahu kapan aplikasi Setelan membuka jendela, tidak membaca isi layar dan tidak melihat aplikasi lain.
- Batasannya: ini pengaman tingkat rumah, bukan kunci mutlak. Anak masih bisa membuka aplikasi lewat Asisten Google, tapi dalam 30 detik Ringan menariknya kembali.

### Jadwal sholat dan azan

Waktu sholat berikutnya tampil di bawah jam, misalnya *"Maghrib 17:56 · 1 j 31 mnt lagi"*. Jadwal lengkap ada di tile **Pengaturan → Jadwal sholat hari ini**.

- Dihitung **offline** dari posisi matahari dengan metode Kemenag (Subuh 20°, Isya 18°, Ashar mazhab Syafi'i), memakai `latitude` dan `longitude` di config.
- Ditambah ihtiyat 2 menit (`prayer.ihtiyatMinutes`). Tanpa ihtiyat, hasilnya untuk Makassar 24 Oktober 2026 sama dengan jadwal Kemenag di Aladhan, kecuali Ashar yang selisih 1 menit karena pembulatan.
- Saat masuk waktu sholat, **azan langsung diputar**, tanpa bel atau pengumuman. Ini berlaku apa pun yang sedang tampil, selama TV menyala; saat TV standby tidak ada suara.
- Video yang sedang diputar berhenti sebentar dan lanjut sendiri setelah azan selesai. Sudah diuji dengan YouTube; aplikasi video lain biasanya sama karena Ringan memakai mekanisme audio focus bawaan Android.
- Selama azan, layar penuh menampilkan ajakan sholat:
  - nama sholat beserta jam dan kota;
  - *Hayya 'alash-shalah* (*marilah menunaikan sholat*), atau untuk Subuh *ash-shalatu khairum minan naum* (*sholat lebih baik daripada tidur*), dalam huruf Arab dan Latin;
  - ajakan *"Yuk, berhenti sejenak, ambil wudhu, dan sholat Maghrib berjamaah."*

  Layar tidak mati atau masuk screensaver selama azan. Tanpa rekaman azan, layar ini tetap tampil 30 detik.
- **Azan tidak bisa dihentikan.** Semua tombol remote diabaikan sampai azan selesai, kecuali volume dan mute. Tombol power tetap berfungsi. Kalau ada aplikasi yang mencoba bersuara, Ringan mengambil alih suaranya lagi sehingga videonya berhenti kembali.
- Rekaman azan yang dipakai sekarang adalah `suara/asli/azan.ogg` (azan di Masjid Nabawi, rekaman ejaz215, CC BY 3.0) dan `suara/asli/azan_subuh.mp3` (azan Subuh di Mardin, rekaman emrahddd, CC0). Sumber dan kewajiban atribusinya dicatat di [suara/asli/SUMBER.md](suara/asli/SUMBER.md).
- Untuk mengganti azan, simpan rekaman lain sebagai `azan.mp3` atau `azan.ogg` (dan boleh `azan_subuh.*` untuk Subuh) di `suara/asli/`, lalu jalankan `./scripts/kirim-suara.sh`. Skrip itu menyamakan volumenya lewat ffmpeg (`brew install ffmpeg`) dan mengirimnya ke TV.
- Coba lewat tile **Pengaturan → Uji azan**. Azan mulai 10 detik kemudian, jadi sempat membuka video untuk melihat videonya berhenti. Uji ini memakai azan untuk waktu sholat berikutnya, dan khusus uji, tombol Kembali bisa menghentikannya.
- Matikan azan dengan `"prayer": {"azan": false}`; layar ajakan sholat tetap tampil sebentar. Matikan jadwal sholat seluruhnya dengan `"prayer": {"enabled": false}`.
- Azan dijalankan layanan aksesibilitas "Ringan: tombol remote", jadi layanan itu harus aktif. Waktu azan tidak dihitung sebagai jam nonton anak.

### Screensaver

Kalau layar utama dibiarkan diam 10 menit, muncul screensaver berlatar hitam. Isinya:
- jam besar dan tanggal;
- cuaca dan sholat berikutnya;
- tiga penerbangan terdekat, bergantian antara keberangkatan dan kedatangan setiap menit.

- **Aman untuk layar:** teks diredupkan, isinya bergeser sedikit setiap menit supaya tidak membekas, dan diperbarui sekali semenit.
- **Malam hari** (selama jam tidur anak, atau pukul 21.00–05.00 kalau tidak ada PIN orang tua), hanya jam besar yang sangat redup yang tampil.
- **Tombol apa pun menutupnya.** Tekanan pertama tidak ikut membuka aplikasi.
- Waktu screensaver tidak dihitung sebagai jam nonton anak. Azan dan notifikasi tetap muncul di atasnya.
- Diatur di **Pengaturan orang tua**:
  - **Screensaver layar utama**: mati, 5, 10, 15, atau 30 menit;
  - **Lihat screensaver sekarang**: pratinjau.

**Screensaver di aplikasi lain** (screensaver sistem) membuat tampilan yang sama muncul saat TV diam di aplikasi lain, misalnya YouTube yang dijeda. Google TV tidak punya menu untuk memilih screensaver dari aplikasi lain, jadi pilihan ini mengubah pengaturan screensaver Android secara langsung:
- Pengaturan ini memakai izin `WRITE_SECURE_SETTINGS` yang sama dengan DNS bebas iklan.
- Waktu mulai screensaver sistem disamakan dengan screensaver layar utama.
- Nilai sebelumnya dikembalikan saat pilihan ini dimatikan.
- Belum pasti Google TV di setiap TV benar-benar menjalankan screensaver dari aplikasi lain. Kalau setelah diaktifkan layar malah mati lebih cepat, matikan lagi pilihan ini.

### DNS bebas iklan

Di menu **Pengaturan orang tua** ada pilihan **DNS bebas iklan**. Pilihan ini memakai DNS pribadi bawaan Android (DNS-over-TLS) untuk menyaring domain iklan dan pelacak di semua aplikasi TV:

| Pilihan | Server | Yang disaring |
| --- | --- | --- |
| AdGuard | `dns.adguard-dns.com` | Iklan dan pelacak |
| AdGuard Keluarga | `family.adguard-dns.com` | Iklan, pelacak, situs dewasa, plus SafeSearch dan Mode Terbatas YouTube |
| Mullvad Keluarga | `family.dns.mullvad.net` | Iklan, pelacak, dan situs dewasa |
| Mati | DNS bawaan TV | — |

- **Butuh izin sekali dari laptop**, karena Android tidak mengizinkan aplikasi biasa mengubah DNS. Jalankan ini sendiri:
  ```bash
  adb shell pm grant id.ringan.launcher android.permission.WRITE_SECURE_SETTINGS
  ```
  Izin ini tetap ada saat Ringan diperbarui, dan hilang kalau Ringan dicopot. Butuh Android 9 atau lebih baru.
- Setelah DNS dipilih, Ringan menunggu 8 detik lalu memastikan internet masih jalan. Kalau server DNS tidak bisa dihubungi, pengaturan sebelumnya dipulihkan otomatis.
- **Iklan YouTube tidak ikut terblokir**, karena iklannya datang dari server yang sama dengan videonya. Yang tersaring adalah iklan dan pelacak di aplikasi lain, browser, dan layanan bawaan TV.
- Kalau suatu saat server DNS-nya mati, TV kehilangan internet. Pilih **Mati** di menu ini; menu Ringan tetap bisa dibuka tanpa internet. Kalau ada aplikasi yang bermasalah setelah DNS diaktifkan, matikan juga dari sini.

## Cuaca, karaoke, dan penerbangan

Semua pengaturan ada di satu file, `config.json`, yang dikirim ke TV lewat adb. File ini berisi API key, jadi sudah dikecualikan di `.gitignore` dan di TV disimpan di folder privat aplikasi.

```bash
cp config.contoh.json config.json
# edit config.json, lalu:
./scripts/kirim-config.sh
```

Tanpa `config.json`, cuaca dan jadwal sholat memakai Makassar, tiga tile karaoke memakai kata kunci bawaan, jatah nonton anak nonaktif (kecuali PIN dibuat di TV), dan kartu penerbangan meminta API key.

`kirim-config.sh` sengaja tidak menutup paksa Ringan, karena Android ikut mematikan layanan aksesibilitas aplikasi yang ditutup paksa. Ringan membaca ulang `config.json` setiap kali layar utamanya dibuka.

### Prakiraan per jam

Kartu cuaca menampilkan 6 jam berikutnya (jam, ikon kecil, suhu), dari permintaan Open-Meteo yang sama tanpa panggilan tambahan. Ikon kecilnya tidak beranimasi supaya tetap ringan.

### API key AeroDataBox

1. Daftar paket **Basic** (gratis) lewat [RapidAPI](https://rapid.aerodatabox.com/pricing) atau [API.Market](https://apimarket.aerodatabox.com/).
2. Pastikan sudah menekan tombol berlangganan paket **Basic**; tanpa itu RapidAPI menolak dengan pesan *"You are not subscribed to this API"*.
3. Salin API key-nya ke `flights.apiKey`, lalu isi `flights.provider` sesuai tempat mendaftar: `"rapidapi"`, `"apimarket"`, atau `"aerodatabox"` (daftar langsung di situs AeroDataBox).
4. Jalankan `./scripts/kirim-config.sh`. Kalau key ditolak, kartu penerbangan di TV menampilkan kode HTTP-nya.

Kartu penerbangan bergantian tiap 10 detik antara keberangkatan dan kedatangan, masing-masing 3 penerbangan terdekat. Keduanya datang dari satu permintaan yang sama. Tiap baris menampilkan logo maskapai di kotak putih; kalau logonya tidak tersedia (misalnya Pelita Air), yang tampil kode maskapai dan namanya. Status hanya ditulis kalau perlu diperhatikan (Batal, Tunda, Boarding, dan seterusnya); penerbangan yang sekadar terjadwal tidak diberi tulisan.

Paket Basic memberi 400 unit per bulan, dan satu kali ambil jadwal bandara memakai 2 unit, jadi sekitar 200 kali per bulan. Karena itu Ringan mengambil jadwal 12 jam ke depan paling sering tiap 4 jam (`refreshMinutes: 240`, paling banyak ±180 kali per bulan), menyimpannya di TV, lalu menyaring penerbangan yang sudah lewat tiap 30 detik tanpa memakai kuota. Akibatnya status seperti Boarding atau Tertunda bisa terlambat sampai 4 jam. Kalau naik ke paket berbayar, perkecil `refreshMinutes`.

Paket gratis hanya untuk penggunaan non-komersial dan wajib mencantumkan sumber data, karena itu ada tulisan "AeroDataBox" di pojok kartu penerbangan. Ganti `flights.airport` dengan kode IATA lain (misalnya `CGK`) untuk bandara lain.

Arti status keberangkatan: Check-in, Boarding, Gate tutup, Berangkat, Tunda dengan jam baru, Batal, dan Dialihkan. Untuk kedatangan: Di udara, Mendarat, Tiba, Tunda, Batal, dan Dialihkan. Penerbangan yang sekadar terjadwal tidak diberi status.

Untuk UPG, AeroDataBox (per Oktober 2026) hanya punya data jadwal, tanpa status langsung. Jadi umumnya tidak ada status selain Batal, dan penerbangan hilang dari kartu begitu jamnya lewat. Status langsung tiap bandara bisa dicek gratis (0 unit) di endpoint `/health/services/airports/{ICAO}/feeds`.

### Status langsung dari FlightAware (opsional, berbayar per pemakaian)

AeroDataBox tidak punya status langsung untuk UPG, dan penerima sinyal ADS-B komunitas belum ada di Sulawesi. FlightAware punya: pesawat yang sedang di udara, perkiraan jam tiba, keterlambatan, gate, dan pembatalan.

Paket **AeroAPI Personal** tidak punya biaya minimum dan memberi gratis US$5 per bulan (US$10 untuk yang mengirim data ADS-B ke FlightAware), khusus penggunaan pribadi. Satu kali ambil daftar keberangkatan atau kedatangan (sampai 15 penerbangan) berharga US$0,005.

1. Buat akun di [flightaware.com](https://www.flightaware.com) (*Join FlightAware*).
2. Di [portal AeroAPI](https://www.flightaware.com/aeroapi/portal/) (*My AeroAPI*), buka **Account and Billing → Manage Subscription**, pilih **Personal**, setujui lisensinya, lalu **Save Changes**. Pastikan *Subscription* tidak lagi tertulis *None*.
3. Di tab **Overview**, tekan **Add API Key** lalu salin key-nya. Selama langganan masih *None*, key yang dibuat tidak akan muncul di daftar.
4. Tempel di `flightaware.apiKey` pada `config.json`, lalu jalankan `./scripts/kirim-config.sh`.

Cara Ringan menjaga biaya:

- Satu pembaruan = 2 panggilan (keberangkatan dan kedatangan) = US$0,01. Pembaruan paling sering tiap `refreshMinutes` (15), dan hanya saat layar utama terlihat.
- Begitu pemakaian bulan ini (bulan kalender UTC) mencapai `monthlyBudgetUsd` (4,5, atau 900 panggilan), Ringan berhenti memanggil FlightAware sampai bulan berikutnya. Hanya panggilan yang berhasil yang dihitung.
- Lisensi AeroAPI Personal (klausul 12) melarang data FlightAware dipakai bersamaan dengan penyedia data penerbangan lain. Karena itu, selama `flightaware.apiKey` diisi, kartu penerbangan **hanya** memakai FlightAware. Kalau batas tercapai, panggilan gagal, atau data lebih tua dari 2 kali `refreshMinutes`, kartu menampilkan keterangannya, bukan jadwal AeroDataBox. Untuk kembali ke AeroDataBox, kosongkan `flightaware.apiKey`.
- Pemakaian bulan ini terlihat di menu Ringan (tile **Pengaturan**).

Penghitung ini hanya mencatat panggilan dari Ringan. Kalau key yang sama dipakai di tempat lain, pantau juga pemakaian di portal AeroAPI.

Arti status FlightAware: Di udara, Mendarat, Tiba, Tunda dengan perkiraan jam baru, Berangkat, Gate (nomor gerbang), Batal, dan Dialihkan.

## Struktur kode

- `MainActivity.kt`: layar Home bergaya Apple TV (jam, sholat, cuaca, kartu penerbangan beserta cache-nya, tile aplikasi, foto latar), pilihan penonton, dan layar terkunci.
- `PinPad.kt`: papan angka PIN gaya iPhone.
- `AllAppsActivity.kt`: grid semua aplikasi.
- `WeatherView.kt`: ikon cuaca beranimasi.
- `AirlineLogos.kt`: unduh dan simpan logo maskapai.
- `RemoteKeyService.kt`: layanan aksesibilitas: penyaring tombol remote, pertanyaan penonton saat TV menyala, penghitung jam nonton anak, dan layar azan.
- `Parental.kt`: penonton, jatah nonton anak, jam tidur, dan kunci Setelan.
- `PrayerTimes.kt`: perhitungan jadwal sholat offline.
- `PrayerCall.kt` dan `AzanPlayer.kt`: azan saat masuk waktu sholat.
- `ParentSettings.kt`: menu pengaturan orang tua di TV, disimpan terpisah dari `config.json`.
- `PrivateDns.kt`: DNS bebas iklan lewat DNS pribadi Android.
- `BoardSaver.kt`: tampilan dan pengaturan screensaver.
- `BoardDream.kt`: screensaver sistem dengan tampilan yang sama.
- `Network.kt`: permintaan ke Open-Meteo dan AeroDataBox, plus terjemahan status penerbangan.
- `FlightAware.kt`: status langsung dari FlightAware AeroAPI.
- `RinganConfig.kt`: membaca `config.json`.
- `AppLoader.kt`, `LauncherPrefs.kt`, `AppActions.kt`: daftar aplikasi, isi layar utama, roda angka, dan cara membuka aplikasi.
- `app/src/main/res/values/colors.xml` dan `dimens.xml`: warna dan ukuran tema Apple TV.

## Lisensi

Kode dan dokumentasi Ringan memakai [lisensi MIT](LICENSE), © 2026 andihzan.

Rekaman azan di `suara/asli/` punya lisensi sendiri dari perekamnya: `azan.ogg` CC BY 3.0 (wajib mencantumkan nama perekam) dan `azan_subuh.mp3` CC0. Rinciannya ada di [suara/asli/SUMBER.md](suara/asli/SUMBER.md).

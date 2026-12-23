## KlikDash 1.13.5-layarpenuh — ayat & dzikir layar penuh, audio Ustadz Muflih Safitra

Fork dari [ashafizullah/klikdash](https://github.com/ashafizullah/klikdash) versi **1.12.3** (versi sumber aslinya). Semua fitur asli tetap sama — launcher headunit, Al-Qur'an offline dengan murattal per ayat, dzikir pagi & petang dengan penghitung, jadwal sholat, dan lain-lain. Yang berbeda dari versi aslinya adalah tambahan berikut:

### Perbedaan dengan versi sumber asli (1.12.3)

| Bagian | Versi asli 1.12.3 | Fork ini 1.13.5-layarpenuh |
| --- | --- | --- |
| Tampilan ayat saat murattal diputar | Ayat tampil di panel kanan, berdampingan dengan daftar surah | Ada mode **layar penuh**: ayat yang diputar memenuhi layar, huruf Arab sebesar yang muat, otomatis mengikuti ayat berikutnya |
| Tombol layar penuh Al-Qur'an | Tidak ada | Ikon **⛶** persegi di kanan atas, di samping tombol TERJEMAH |
| Penanda bacaan murattal | Tidak ada | Warna kuning **menyapu huruf Arab dari kanan ke kiri** seperti lirik karaoke, kecepatannya mengikuti kaidah tajwid (mad, ghunnah, ikhfa/iqlab/idgham, tasydid, qalqalah, waqaf) |
| Navigasi di layar penuh | — | Tombol ‹ ⏯ › dan TUTUP **hilang sendiri setelah 3,5 detik** tanpa sentuhan; ruangnya dipakai huruf Arab; sentuh layar untuk memunculkannya lagi |
| Ayat panjang di layar penuh | — | Huruf dioptimalkan memakai seluruh tinggi layar setelah navigasi hilang, tetap utuh tanpa scroll |
| Tampilan dzikir | Bacaan tampil di panel kanan dengan daftar di kiri | Ada mode **layar penuh dzikir**: hanya huruf Arab dan navigasi, dengan sapuan warna tajwid yang sama; tombol ikon ⛶ di samping tombol PUTAR/JEDA |
| Audio dzikir | Rekaman KlikDash + murattal Alafasy, diunduh sekali (±6 MB) | Pilihan sumber audio **BAWAAN / USTADZ MUFLIH SAFITRA** di menu Audio dzikir; bawaan sekarang rekaman **Ustadz Muflih Safitra** per bacaan, sudah termasuk di APK, langsung bisa diputar offline tanpa unduh |
| Ukuran APK | ±1,5 MB | ±7,1 MB (termasuk 23 potongan audio dzikir Ustadz Muflih Safitra) |
| Tanda tangan APK | Kunci resmi upstream | Kunci fork amzptk — tidak bisa menimpa KlikDash resmi, uninstall dulu sebelum memasang |

### Cara memakai fitur baru

1. **Ayat layar penuh:** buka Al-Qur'an, putar ayat, ketuk ikon **⛶** di samping TERJEMAH. Latin dan terjemahan mengikuti pengaturan LATIN/TERJEMAH yang aktif.
2. **Dzikir layar penuh:** buka Dzikir, ketuk ikon **⛶** di samping PUTAR/JEDA.
3. **Ganti sumber audio dzikir:** ketuk tombol LANJUT/SATU BACAAN di kiri bar pemutar dzikir, lalu pilih BAWAAN atau USTADZ MUFLIH SAFITRA.

### Pasang

1. Salin APK ke flashdisk, buka lewat file manager headunit, ketuk INSTALL lalu OPEN.
2. Kalau KlikDash resmi (upstream) sudah terpasang, uninstall dulu — tanda tangannya berbeda, dan pengaturan serta unduhan teks/audio mungkin perlu diulang.
3. Jadikan tampilan utama, lalu buka Al-Qur'an dan unduh teksnya sekali saat ada internet.

### Catatan

- Android 7.0 atau lebih baru; dirancang untuk headunit landscape, misalnya 1280×720.
- Sapuan warna adalah perkiraan dari kaidah tajwid yang dipetakan ke durasi audio, bukan penanda waktu per kata dari rekaman; pada waqaf pilihan qari, sapuan bisa sedikit mendahului atau tertinggal.
- Rekaman dzikir Ustadz Muflih Safitra, M.Sc. dari kanal resmi beliau (Telegram @dzikirmuflihsafitra).
- Berkas `.sha256` untuk memeriksa keutuhan unduhan.

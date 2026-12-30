# Gotcha: spesifikasi

Status: **revisi 4, disetujui** (30 Desember 2026). Hasil tahap 0 ada di [UJI_TAHAP_0.md](UJI_TAHAP_0.md).

## 1. Siapa dan masalahnya

Pengguna Android yang tidak paham bahasa di layar atau di video tanpa CC, dan tidak mau berlangganan aplikasi berbayar atau bolak-balik screenshot → Lens → pilih foto. Perangkat acuan: OPPO Find X9 (MediaTek MT6993, RAM 16 GB, Android 17). Dipakai sendiri dulu.

## 2. Alur utama

**Mode Teks (aplikasi, web, gambar, atau manga)**
1. Ketuk gelembung melayang. Tahan gelembung yang sama untuk caption. Gestur asisten juga bisa, bila HP menyediakannya.
2. Layar membeku di tempat, dan terjemahan langsung menimpa teks aslinya seperti Google Lens.
3. Tekan Back: kembali ke posisi scroll semula, karena aplikasi di bawahnya tidak pernah ditinggalkan.

**Mode Caption (video tanpa CC)**
1. Tahan gelembung, atau ketuk tile panel cepat, lalu setujui dialog rekam dari Android. Ulangi untuk mematikan; tidak pernah menyala sendiri.
2. Putar video di YouTube, web LMS, atau pemutar lain. Sumbernya audio internal HP, bukan mikrofon. Subtitle melayang menampilkan terjemahan, dengan teks asli sebagai pilihan.

**Terjemahkan teks (diblok, dibagikan, atau diketik)**
1. Blok teks di aplikasi mana pun, lalu pilih Terjemahkan. Lembarnya muncul di atas aplikasi itu.
2. Salin, dengarkan, atau langsung ganti teks aslinya, misalnya untuk membalas pesan dalam bahasa Inggris. Teks yang sudah berbahasa tujuan otomatis diterjemahkan ke arah sebaliknya.

**Bahasa tujuan:** Indonesia atau Inggris. Bisa diganti di layar utama, di bilah hasil terjemahan, di caption yang sedang berjalan, dan di lembar teks. Bahasa asalnya selalu dikenali sendiri.

**Bolak-balik halaman:** balon yang pernah diterjemahkan langsung tampil dengan arti yang sama. Halamannya dikenali dari sidik gambarnya, juga saat tergeser atau sebagian balonnya tertutup bilah peramban, jadi tidak dibaca ulang. Ingatannya hanya di RAM; hilang saat gelembung disembunyikan atau aplikasinya dimatikan.

## 3. Kriteria terima

Angka latensi adalah target, belum hasil ukur.

1. Mode Teks dipanggil di Chrome, Instagram, dan sebuah gambar: terjemahan pertama menimpa teks ≤ 1,5 detik.
2. Halaman manga Jepang dengan teks vertikal: setiap bubble terbaca sebagai satu kalimat utuh dan terjemahannya digambar di dalam bubble yang sama. Dalam uji 10 halaman, ≥ 90% bubble terdeteksi.
3. Back menutup terjemahan, dan posisi scroll aplikasi di bawahnya tidak berubah.
4. Video YouTube, rekaman kuliah di Chrome, dan satu pemutar lokal, tanpa CC, berbahasa Inggris, Jepang, atau Korea: terjemahan mulai tampil ≤ 1 detik dan lengkap ≤ 2 detik setelah ucapannya selesai (median), dan kata yang sudah tampil tidak berubah.
5. Dalam uji buta 30 kalimat nyata, user menilai terjemahan mesin utama lebih baik daripada ML Kit.
6. Caption berjalan 30 menit tanpa crash dan tanpa jeda yang makin membesar.
7. Setelah model terunduh, kedua mode berjalan dalam mode pesawat.
8. **Gagal:** audio diblokir aplikasi, atau layar dilindungi (misalnya perbankan). User melihat alasannya dan langkah berikutnya, bukan kotak kosong.
9. **Gagal:** layar terkunci dan Android menghentikan sesi. Layanan berhenti bersih, dan notifikasi menawarkan mulai lagi.

## 4. Tidak termasuk sekarang

iOS, rilis Play Store, dubbing, panggilan telepon atau video call, Netflix/Disney+/Spotify lewat audio internal, melatih model sendiri, akun, dan sinkronisasi.

## 5. Arsitektur

```
MODE TEKS     sesi asisten → screenshot → OCR + posisi → ML Kit (cepat) → tampil → Gemma 4 mengganti per baris

MODE CAPTION  AudioPlaybackCapture → 16 kHz mono → simpan suara sejak kalimat terakhir (Silero VAD)
              → Cohere Transcribe membaca ulang tiap jeda → kalimat dilepas saat isinya tuntas
              → Gemma, satu percakapan sepanjang video → dua baris bergulir, tiap kalimat di barisnya sendiri
```

| Bagian | Pilihan | Alasan | Yang ditolak |
| --- | --- | --- | --- |
| Aplikasi | Kotlin native + Compose | Semua inti fitur adalah API sistem Android | Flutter/React Native: intinya tetap harus ditulis native |
| Tangkap layar | Jadi asisten digital bawaan (`VoiceInteractionSession.onHandleScreenshot`) | Tanpa dialog per sesi, Back ditangani sistem | AccessibilityService: diblokir Android 17 saat Advanced Protection aktif, izinnya jauh lebih luas |
| Suara | Cohere Transcribe 2.0 nano 4-bit (348 MB) lewat onnxruntime | 14 bahasa dalam satu model, paling sedikit salah di podcast, bertanda baca (docs/UJI_CAPTION.md) | Parakeet: kehilangan kata saat ada musik atau orang bersahutan. Qwen3-ASR dan SenseVoice: gagal di data yang sama |
| Terjemahan cepat, Mode Teks | ML Kit (59 bahasa, ± 30 MB per bahasa) | Paling cepat, offline | |
| Terjemahan utama | Gemma 4 E4B lewat LiteRT-LM (3,5 GB) untuk RAM di atas 11 GB, selain itu E2B (2,5 GB) | Bisa diberi konteks kalimat sebelumnya; E4B jauh lebih wajar bahasanya | Hy-MT3 1.8B: kaku dan mencampur konteks. Gemini Nano: dibatasi di latar belakang dan berkuota |
| OCR | ML Kit (Latin, Jepang, Korea, Mandarin); baris berhuruf Kiril dibaca ulang dengan PP-OCRv5 eslav (8 MB, ikut di APK) | Ringan, posisi teks tersedia | Arab dan Thai belum |
| Manga dan komik | Detektor bubble `ogkalu/comic-text-and-bubble-detector` + `manga-ocr` (± 140 MB), keduanya ONNX, Apache-2.0 | Dilatih untuk teks vertikal dan furigana; satu bubble dibaca sebagai satu kesatuan | ML Kit saja: urutan kolom vertikal sering kacau |

**Model tidak dilatih sendiri.** Semuanya transformer atau turunannya yang sudah jadi dan tinggal diunduh. Fine-tuning baru dipertimbangkan bila kriteria 5 gagal pada jenis konten tertentu dan ada data pasangannya.

## 6. Batas dari Android yang tidak bisa diakali

- Hanya ada satu asisten bawaan. Selama aplikasi ini dipakai, gestur asisten tidak memanggil Google/Gemini. Bisa dikembalikan di setelan.
- Mode Caption tetap memunculkan dialog persetujuan di setiap sesi, dan sesi berhenti saat layar dikunci.
- Aplikasi lain boleh menolak audionya ditangkap. Audio panggilan tidak bisa ditangkap, termasuk kelas langsung lewat Meet atau Zoom di browser (Chrome menandainya sebagai komunikasi suara, bukan media). Rekaman kuliah biasa bisa.
- Layar ber-`FLAG_SECURE` tidak bisa dibaca; tidak diakali.
- Android 17 hanya memberi gambar layar bila aplikasi ini punya jendela yang terlihat saat memintanya. Gelembungnya memenuhi syarat itu, jadi jangan disembunyikan sebelum `showSession`. Permintaannya juga harus memakai `SHOW_WITH_ASSIST` dan `SHOW_WITH_SCREENSHOT` sekaligus.
- Aplikasi Setelan menyembunyikan semua jendela melayang, termasuk gelembung.

- Android mematikan izin "Gunakan screenshot" setiap kali asisten diganti. Panduan awal harus mengantar user menyalakannya, dan aplikasi memeriksanya setiap dibuka.
- Mode Caption memakai 5,4–6,2 GB memori, hampir semuanya Gemma. Model dimuat saat modenya dipakai dan dilepas setelah menganggur.

## 7. Data dan keamanan

- Audio, gambar layar, dan ingatan terjemahan hanya di memori: tidak disimpan, tidak dikirim, tidak masuk log.
- Teks di layar dan ucapan adalah input tak tepercaya bagi Gemma, jadi dibungkus pembatas (`bungkusLayar`). Keluarannya hanya ditampilkan sebagai teks, tidak pernah dijalankan.
- Internet hanya untuk mengunduh model, diperiksa dengan SHA-256.
- Yang disimpan hanya setelan. Bila hilang, cukup diatur ulang.
- Bila mesin cloud dipilih nanti: mati secara bawaan, kunci API di Keystore, dan UI menyebut bahwa teks dikirim keluar.
- ONNX Runtime 1.32 membawa pengirim telemetri. Bagian itu dicabut dari manifest dan dimatikan saat mesinnya dibuat.
- Periksa sebelum rilis: metrik yang dikirim ML Kit (bukan isi teksnya), dan isi lisensi model OpenMDW-1.1.

## 8. Risiko terbesar dan cara mengujinya paling awal

1. **Tiga model sekaligus membuat HP panas atau tertinggal.** Terjadi: sesudah beberapa menit HP hangat (kulit 44 °C) dan mengurangi kecepatannya, caption melambat ± 1 detik, tetapi 20 menit terus-menerus tidak ada yang gagal. Peredamnya: pengenal suara 4-bit satu utas (tenaga CPU sepertiganya), membaca paling banyak sepertiga waktu.
2. **Gemma 4 E2B belum terbukti lebih baik untuk Indonesia.** Uji: 30 kalimat, dibandingkan buta dengan ML Kit dan Hy-MT2. Cadangan: mesin cloud.
3. **ColorOS membatasi asisten pihak ketiga.** Uji: panggil dari gestur dan pastikan screenshot diterima. Hasil: gelembung cukup, MediaProjection tidak diperlukan. Menahan tombol daya di ColorOS membuka menu matikan, bukan asisten.
4. **YouTube atau Chrome memberi audio senyap.** Uji: rekam 10 detik dari masing-masing dan ukur sinyalnya.

## 9. Irisan kerja

| # | Hasil yang bisa dicoba | Bukti |
| --- | --- | --- |
| 0 | Aplikasi uji untuk keempat risiko di atas | Angka dari Find X9 dan hasil uji buta. **Titik lanjut atau berhenti** |
| 1 | Mode Teks lengkap, termasuk manga | Kriteria 1, 2, 3 |
| 2 | Mode Caption lengkap | Kriteria 4, 6, 7 |
| 3 | Pilihan bahasa, tile, gaya subtitle, semua keadaan gagal | Kriteria 8, 9 |
| 4 | Opsional: mesin cloud, OCR tambahan, riwayat transkrip | Ditentukan nanti |

## 10. Sumber utama

- Sesi asisten: https://developer.android.com/reference/android/service/voice/VoiceInteractionSession
- Tangkap audio: https://developer.android.com/media/platform/av-capture
- MediaProjection: https://developer.android.com/media/grow/media-projection
- Kebijakan audio Chromium (`kAllowAudioPlaybackCapture`): https://github.com/chromium/chromium/blob/159.0.8154.112/media/base/media_switches.cc
- Cohere Transcribe 2.0 nano (Apache-2.0): https://huggingface.co/CohereLabs/cohere-transcribe-2.0-nano dan https://github.com/k2-fsa/sherpa-onnx/releases/tag/asr-models
- Silero VAD (MIT): https://github.com/snakers4/silero-vad
- Gemma 4 E2B (Apache-2.0): https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm
- Hy-MT2: https://arxiv.org/html/2605.22064v1
- ML Kit: https://developers.google.com/ml-kit/language/translation dan https://developers.google.com/ml-kit/vision/text-recognition/v2/languages
- Batas Gemini Nano: https://developers.google.com/ml-kit/genai
- OCR manga: https://huggingface.co/kha-white/manga-ocr-base dan https://huggingface.co/ogkalu/comic-text-and-bubble-detector
- Penerjemah manga dengan alur serupa: https://github.com/marufmoinuddin/Panelglass (Apache-2.0)
- Proyek sejenis: https://github.com/AM-RTS/Scanify, https://github.com/Soebb/livelens (GPL-3.0), https://github.com/LittleCatAlex/SokuSub (MIT)

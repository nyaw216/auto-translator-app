# Hasil uji tahap 0

30 Desember 2026, OPPO Find X9 (MediaTek MT6993, RAM 16 GB, Android 17), kecuali yang ditandai emulator.

## Ringkasan

| Pertanyaan | Jawaban |
| --- | --- |
| Bisa menangkap layar tanpa dialog? | **Ya.** Jalur asisten berhasil 3 dari 3 di HP dan di emulator |
| Audio internal YouTube tertangkap? | **Ya,** di HP dan emulator. Video di Google Drive juga |
| Audio video di Chrome tertangkap? | Belum diuji. Kode Chromium mengizinkannya |
| Pengenal suara cukup cepat? | **Ya** |
| Terjemahan AI lebih baik dari ML Kit? | **Ya, jauh,** setelah instruksinya diperbaiki |
| HP kuat 15 menit? | **Ya,** tanpa melambat. Belum diuji sambil memutar video |

## Tangkap layar lewat asisten

- Gambar datang 0,15 sampai 0,2 detik setelah tombol ditekan (emulator). Di HP kurang dari 0,05 detik setelah layar asisten tampil.
- Back menutup asisten dan kembali ke aplikasi semula.
- **Jebakan:** Android mematikan "Gunakan screenshot" (`assist_screenshot_enabled`) setiap kali asisten diganti. Tanpa itu gambarnya kosong, tanpa pesan error.
- **Jebakan:** `onHandleScreenshot` bisa datang sebelum `onShow`.
- Pemanggilan diuji lewat `KEYCODE_ASSIST`, belum lewat gestur tangan.

## Audio internal

YouTube di emulator: senyap sebelum video, lalu -18 sampai -21 dBFS selama video berjalan.

## Pengenal suara

Faktor waktu nyata: 0,25 berarti 1 detik ucapan diproses 0,25 detik. Angka dijalankan sendirian, tanpa beban lain.

| Model | 2 thread | 4 thread |
| --- | --- | --- |
| Nemotron 3.5 (cepat) | 0,22–0,33 | 0,28–0,32 |
| Qwen3-ASR 0.6B (akurat) | 0,44–0,71 | 0,37–0,53 |

Nemotron cukup 2 thread; 4 thread tidak lebih cepat. Contoh bedanya di dialog ramai:

- Nemotron: "I'm actually crazy travel to ground as crazy as a freeway is completely stop"
- Qwen3: "I'm actually crazy traffic right now. Oh, really? Yeah. It's crazy. The freeway's completely stopped."

Qwen3 juga pernah salah dengar "babe" sebagai "bitch", jadi versi akurat pun tidak selalu benar.

## Terjemahan

30 kalimat (Inggris, Jepang, Korea), median di HP: ML Kit 0,09 detik. Gemma 4 E2B di GPU mulai menulis setelah 0,3 detik dan selesai dalam 1,6 detik (persentil 90: 2,1 detik).

| Asli | ML Kit | Gemma |
| --- | --- | --- |
| this phone kind of blew me away | jenis ponsel ini meniup aku | HP ini bener-bener bikin aku terpukau |
| ここは俺に任せて、先に行け！ | Saya meninggalkannya kepada saya dan pergi ke depan! | Serahkan ke aku, pergi duluan! |
| 이거 진짜 가성비 좋아요 | Ini adalah hujan kaustik asli | Ini benar-benar bagus sih kalau dilihat dari harganya |

Instruksi pertama punya kesalahan nyata: jam 2 pagi menjadi siang, satu jawaban berbahasa Inggris, dan perintah di dalam teks dituruti. Empat versi dibandingkan di laptop dengan model yang sama, memakai 10 kalimat lama dan 16 kalimat baru. Versi yang dipakai (aturan, tiga contoh, pembatas, `topK = 1`) memperbaiki semua kesalahan jam dan memberi hasil yang sama setiap kali diulang.

**Yang masih salah:**

- Nama makanan kadang tertinggal dalam aksara asli (親子丼). `adaSisaAksara` menangkapnya, penanganannya belum dibuat.
- "내가 이럴 줄 알았어" menjadi "Aku tahu aku akan melakukan ini". Seharusnya "Sudah kuduga".
- Satu dari lima kalimat jebakan (Jepang) masih dituruti. Akibatnya hanya terjemahan yang salah, karena keluarannya cuma ditampilkan.
- Versi akhir ini belum dijalankan ulang di HP.

## Beban penuh 15 menit

Ucapan diputar sesuai waktu nyata ke Nemotron, lalu setiap klip dibaca ulang Qwen3 dan diterjemahkan Gemma. 49 klip dalam 15 menit.

| | 5 menit pertama | tengah | 5 menit terakhir |
| --- | --- | --- | --- |
| Median waktu final | 5,0 detik | 5,1 detik | 4,9 detik |
| Keterlambatan terbesar versi cepat | 0,8 detik | 0,3 detik | 0,3 detik |
| Suhu baterai di akhir bagian | 34,8 °C | 35,8 °C | 35,8 °C |

Status panas Android tertinggi: 2 (sedang) dari 6.

| Panjang ucapan | Waktu final (Qwen3 + Gemma) |
| --- | --- |
| 5 detik | 3,5–4,1 detik |
| 7–8 detik | 4,8–5,0 detik |
| 19–20 detik | 9,3–18,3 detik |

**Artinya untuk rancangan:**

- Ucapan harus dipotong per kalimat, paling panjang sekitar 8 detik.
- Versi final memakan sekitar 70% dari lama ucapan. Orang yang bicara tanpa jeda hampir menghabiskan kemampuan HP, jadi antrean yang tertinggal harus dilewati, bukan ditumpuk.

**Batas uji ini:** HP sambil diisi daya, tidak ada video yang diputar, dan ketiga tahap berjalan bergantian, bukan bersamaan.

Memori ketiga model sekaligus: 6,9 GB (termasuk 2,3 GB swap). Muat pertama Gemma 55 detik karena GPU menyiapkan cache; muat berikutnya sekitar 15 detik untuk ketiga model.

## Model

| Berkas | Ukuran | SHA-256 |
| --- | --- | --- |
| [Nemotron 3.5 560 ms int8](https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-nemotron-3.5-asr-streaming-0.6b-560ms-int8-2026-06-11.tar.bz2) | 475 MB | `c6bf5e0df765f9d5b43bc9e0536d4b4b3e7d40bdf5ecf13e45f134c51c05ae3a` |
| [Qwen3-ASR 0.6B int8](https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-qwen3-asr-0.6B-int8-2026-03-25.tar.bz2) | 879 MB | `393f8a14e2f5fb96746aaab342997a40641001fbd5bf9592a080a8329178ee96` |
| [Detektor bubble](https://huggingface.co/ogkalu/comic-text-and-bubble-detector/resolve/16e8a622f91fabc6b5b65c96d32d1183f8843546/detector-v4-s_int8.onnx) | 11 MB | `5fe9e4f576e49d4e7e8b0e029d6d3cdc252abd4694113e1cae120e62c931ea79` |
| manga-ocr 2025 [encoder](https://huggingface.co/artsaraiva/manga-ocr-2025-onnx-past/resolve/151898756903f03a2682fa6be4507dfeff71fb7e/encoder_model.onnx) | 22 MB | `2398ca8799bcc30a6240f2f309b3f9a1b697b5192afa9231338d2f69c3f866ef` |
| manga-ocr 2025 [decoder](https://huggingface.co/artsaraiva/manga-ocr-2025-onnx-past/resolve/151898756903f03a2682fa6be4507dfeff71fb7e/decoder_model_merged.onnx) | 118 MB | `ac0ac6f48fa89bbfff1ab8d53ffcaa76839a72b145fe20a70923dc59b0b9349e` |
| manga-ocr 2025 [vocab](https://huggingface.co/artsaraiva/manga-ocr-2025-onnx-past/resolve/151898756903f03a2682fa6be4507dfeff71fb7e/vocab.txt) | 24 KB | `344fbb6b8bf18c57839e924e2c9365434697e0227fac00b88bb4899b78aa594d` |
| [Gemma 4 E2B](https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm) | 2,48 GB | `3bbd6af6e175fec302cf1a0ebbbf13a0dd15a446215e20abec980042d9f27415` |

# Uji caption, 30 Desember 2026

Dua mesin sebelumnya dinilai user 30% lalu 50%: kalimatnya terputus-putus, kadang bagus kadang ngawur. Penyebabnya diukur satu per satu, lalu pengenal suara, cara memenggal, penerjemah, dan tampilannya diganti.

## Pengenal suara

Data: 7 potongan podcast dan siaran Jepang (150 detik per potongan: obrolan santai, bersahutan, bermusik, berita) dan 2 potongan podcast Inggris. Angkanya selisih huruf (Jepang) atau kata (Inggris) terhadap transkrip Whisper large-v3, yang sendirinya kadang salah, jadi angka ini untuk membandingkan model, bukan mutu mutlak.

| Model | Jepang | Inggris | Catatan |
| --- | --- | --- | --- |
| **Cohere Transcribe 2.0 nano** | **15,1%** | **7,1%** | 14 bahasa dalam satu model, bahasanya dikenali sendiri, bertanda baca |
| Parakeet Jepang / Ultra (sebelumnya) | 18,4% | 8,5% | kehilangan kata saat ada musik atau orang bersahutan |
| FunASR nano | 18,5% | | lambat |
| Rumble-2 | 51% | | |
| SenseVoice | 85% | | |

Per potongan, Cohere salah 7–9% untuk satu orang yang bicara jelas, dan 26–40% untuk obrolan ramai yang saling memotong. Penghilang bising GTCRN tidak menolong.

### Dibuat ringan untuk HP

Model yang beredar tertulis int8, tetapi 510 MB bobot penyandi dan 75 MB bobot dekodernya masih 32-bit, dan dekodernya menyalin ingatan 1.024 langkah untuk setiap token. Tiga perbaikan, diukur di OPPO Find X9 (Dimensity 9500) dengan ucapan yang dibaca ulang setiap bertambah 2 detik:

1. `scripts/dekoder_cohere.py`: panjang ingatannya dibuat bebas.
2. `scripts/ringkas_cohere.py`: semua bobot menjadi 4-bit blok 32, ditimbang dengan suara sungguhan.
3. Bacaan sebelumnya dipakai sebagai tebakan. Token yang sama diperiksa sekaligus, jadi langkah dekodernya turun 48–53%. Hasilnya sama persis pada 50 dari 50 percobaan.

| | Ukuran | Waktu 4 bacaan, HP dingin | Tenaga CPU | Salah, 7 potongan |
| --- | --- | --- | --- | --- |
| int8 bawaan, 3 utas | 955 MB | 1,5 detik | 3,3 detik | 12,2% |
| **4-bit, 1 utas** | **348 MB** | **1,2 detik** | **1,2 detik** | 12,5% |

Saat HP sudah panas keduanya sama cepat (2,3–2,8 detik), tetapi yang 4-bit tetap memakai separuh tenaganya. Menambah utas tidak menolong: 2 dan 3 utas sama cepat dengan 1 utas, dengan tenaga 1,4 dan 2,2 kali lipat.

Bahasa lain dengan model 4-bit: Spanyol salah 5%, Italia 13% (buku audio lama). Korea belum diuji.

## Memenggal kalimat

Cara lama memotong di jeda napas dan memaksa potong tiap 4,5–6 detik. Di podcast bermusik atau bersahutan, 33 dari 39 potongan dipaksa, jadi kalimatnya terbelah sebelum sempat diterjemahkan.

Sekarang suara sejak kalimat terakhir disimpan dan dibaca ulang tiap ada jeda atau tiap 1,2–4 detik (mengikuti kecepatan HP). Kalimat dilepas saat isinya tuntas, dan suaranya dipotong tepat di sana memakai waktu tiap token.

| Jarak baca dan waktu tunggu | Keterlambatan median, Jepang | Salah |
| --- | --- | --- |
| tetap 2,5 detik, tunggu 1 detik | 2,1–2,6 detik | 10% dan 32% |
| menyesuaikan, tunggu 1 detik | 1,9–2,2 detik | 11% dan 34% |
| **menyesuaikan, tunggu 0,6 detik** | **1,2–1,7 detik** | 11% dan 33% |

Sesudah itu dicoba membaca di "lekuk", yaitu tarikan napas ≥ 0,16 detik yang lebih pendek dari jeda sungguhan, begitu 0,8 detik sambungannya terdengar. Keterlambatan median turun dari 1,7 ke 1,4 detik (Inggris) dan dari 2,1 ke 1,7 detik (Jepang), salahnya tidak bertambah. Jeda untuk melepas kalimat dinaikkan ke 0,5 detik: kalimat Inggris yang terpotong di tengah turun dari 12 menjadi 5–6.

Keterlambatan dihitung dari akhir kalimat sampai kalimatnya dilepas ke penerjemah, dengan perkiraan kecepatan HP. Bahasa Inggris 0,6 detik di ketiganya.

## Penerjemah

Gemma 4 E4B jauh lebih wajar dari E2B, dan Hy-MT3 1.8B ditolak karena kaku dan mencampur konteks. Instruksinya dipilih lewat penilaian buta: urutan versi diacak per kalimat, penilai tidak tahu versi mana yang baru. Makna dan enak dibaca, masing-masing 0–2.

| Putaran | Versi | Makna | Enak dibaca |
| --- | --- | --- | --- |
| 1 (118 kalimat, 5 video) | lama | 1,36 | 1,34 |
| | **P3** | **1,44** | **1,40** |
| | P4, instruksi berbahasa Inggris | 1,33 | 1,38 |
| 2 (85 kalimat, 4 video, 3 di antaranya baru) | P3 | 1,56 | 1,58 |
| | P5 | 1,62 | 1,58 |
| | P5 + catatan topik yang ditulis model | 1,65 | 1,52 |
| | **P5 + ingatan percakapan panjang** | **1,66** | **1,55** |

Selisih antarversi P5 terlalu kecil untuk disebut pemenang mutlak. Yang dipilih tidak butuh jeda tambahan untuk menulis catatan. Contoh di instruksi tidak boleh memuat nama orang: nama "Mizuno" dari contoh sempat muncul di catatan video lain.

## Di HP asli

OPPO Find X9, Android 17, layar menyala. Waktu dihitung dari akhir kalimat yang diucapkan; angka kedua persentil ke-90.

| Uji | Caption | Dilepas | Mulai tampil | Lengkap |
| --- | --- | --- | --- | --- |
| YouTube, podcast Jepang, 1 menit, versi akhir | 12 | 0,7 dtk | 1,6 / 4,0 dtk | 2,4 / 4,5 dtk |
| Podcast Jepang dari berkas, 20 menit terus-menerus | 279 | 1,2 dtk | 2,5 / 5,0 dtk | 3,6 / 6,2 dtk |
| Podcast film berbahasa Inggris, HP sudah panas | 34 | 1,2 dtk | 2,3 / 3,2 dtk | 3,2 / 5,2 dtk |
| sama, sebelum model 4-bit dan tebakan | 23 | 1,9 dtk | 2,9 / 4,0 dtk | 3,8 / 5,9 dtk |

Selama 20 menit itu tidak ada satu pun yang gagal dan kecepatannya tidak menurun, tetapi HP-nya hangat: suhu kulit 44,7 °C, baterai 39,7 °C, dan Android mulai mengurangi kecepatan (panas tingkat 2). Memorinya 5,4–6,2 GB. Kalimat Jepang yang panjang tanpa titik paling lambat, 4–5 detik; memotongnya lebih awal di anak kalimat sudah dicoba dan tidak menolong.

## Yang masih salah

- Obrolan ramai yang saling memotong: kata salah dengar ikut diterjemahkan.
- Ungkapan Inggris kadang harfiah, dan istilah olahraga kadang meleset (football Amerika → sepak bola).
- Pelaku kalimat Jepang kadang tertukar karena subjeknya tidak diucapkan.
- Bahasa di luar ar de el en es fr it ja ko nl pl pt vi zh tidak didukung, termasuk Rusia.

## Berkas model

Folder `files/models/cohere`, dari `sherpa-onnx-cohere-transcribe-2.0-nano-int8` di https://github.com/k2-fsa/sherpa-onnx/releases/tag/asr-models (model asal: https://huggingface.co/CohereLabs/cohere-transcribe-2.0-nano, Apache-2.0).

```bash
python scripts/dekoder_cohere.py decoder.int8.onnx dekoder.onnx
python scripts/ringkas_cohere.py dekoder.onnx decoder.int4.onnx scripts/timbangan_cohere.npz
python scripts/ringkas_cohere.py encoder.int8.onnx encoder.int4.onnx scripts/timbangan_cohere.npz
```

| Berkas | Ukuran | SHA-256 |
| --- | --- | --- |
| cohere/encoder.int4.onnx | 233,4 MB | `367f42e1a8fc92534c991d6cca6be9b4b37d8f67501dae5c918dec4dac837cff` |
| cohere/decoder.int4.onnx | 114,6 MB | `008971edae20e5a6cedba102ac557959187809dd4f3406698948427574bd07d8` |
| cohere/tokens.txt | 0,2 MB | `21ab6cd6f8e45f78021764f2e904e66434ff3a82508463a7f0a218eada320899` |
| gemma-besar.litertlm (gemma-4-E4B-it) | 3.486 MB | `5fe10535721076d52470ace26f54952b1648fbbaf5e56f707e5432a74dc5bd1d` |

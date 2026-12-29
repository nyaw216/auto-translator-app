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

Aslinya dekoder Cohere menyalin ingatan 1.024 langkah untuk setiap token. `scripts/dekoder_cohere.py` membuatnya bebas ukuran: bebannya turun dari 0,175 menjadi 0,076 detik per detik suara di laptop.

## Memenggal kalimat

Cara lama memotong di jeda napas dan memaksa potong tiap 4,5–6 detik. Di podcast bermusik atau bersahutan, 33 dari 39 potongan dipaksa, jadi kalimatnya terbelah sebelum sempat diterjemahkan.

Sekarang suara sejak kalimat terakhir disimpan dan dibaca ulang tiap ada jeda atau tiap 1,2–4 detik (mengikuti kecepatan HP). Kalimat dilepas saat isinya tuntas, dan suaranya dipotong tepat di sana memakai waktu tiap token.

| Jarak baca dan waktu tunggu | Keterlambatan median, Jepang | Salah |
| --- | --- | --- |
| tetap 2,5 detik, tunggu 1 detik | 2,1–2,6 detik | 10% dan 32% |
| menyesuaikan, tunggu 1 detik | 1,9–2,2 detik | 11% dan 34% |
| **menyesuaikan, tunggu 0,6 detik** | **1,2–1,7 detik** | 11% dan 33% |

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

## Yang masih salah

- Obrolan ramai yang saling memotong: kata salah dengar ikut diterjemahkan.
- Ungkapan Inggris kadang harfiah, dan istilah olahraga kadang meleset (football Amerika → sepak bola).
- Pelaku kalimat Jepang kadang tertukar karena subjeknya tidak diucapkan.
- Bahasa di luar ar de el en es fr it ja ko nl pl pt vi zh tidak didukung.

## Berkas model

Folder `files/models/cohere`, dari `sherpa-onnx-cohere-transcribe-2.0-nano-int8` di https://github.com/k2-fsa/sherpa-onnx/releases/tag/asr-models (model asal: https://huggingface.co/CohereLabs/cohere-transcribe-2.0-nano, Apache-2.0). `decoder.int8.onnx` harus dilewatkan `scripts/dekoder_cohere.py` dulu.

| Berkas | Ukuran | SHA-256 |
| --- | --- | --- |
| cohere/encoder.int8.onnx | 754,6 MB | `7625f9d004119645e2060e4838ac89eeece62b7908d69b210a4d33af56723104` |
| cohere/decoder.int8.onnx (sesudah skrip) | 199,8 MB | `723c28392fef0dfc2dcc47f21ef0fdccc85099cd6cb36c69f7f697676bd1f469` |
| cohere/tokens.txt | 0,2 MB | `21ab6cd6f8e45f78021764f2e904e66434ff3a82508463a7f0a218eada320899` |
| gemma-besar.litertlm (gemma-4-E4B-it) | 3.486 MB | `5fe10535721076d52470ace26f54952b1648fbbaf5e56f707e5432a74dc5bd1d` |

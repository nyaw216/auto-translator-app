# Uji caption, 30 Desember 2026

Versi pertama dinilai user 30%: lambat, terjemahannya berubah-ubah selama orang bicara, dan baris lama tersangkut. Mesin dan tampilannya diganti seluruhnya.

## Pengenal suara

Data: 22 klip rapat telepon berbahasa Inggris (Earnings-22) dan 21 klip siaran TV Jepang (ReazonSpeech), masing-masing ± 150 detik. Inggris dihitung per kata, Jepang per huruf. Transkrip Earnings-22 menyertakan gagap, dan sebagian klip ReazonSpeech tidak pas dengan suaranya, jadi kesalahan sebenarnya lebih kecil dari angkanya.

| Model | Inggris | Jepang | Jepang, 9 klip pertama |
| --- | --- | --- | --- |
| **Parakeet Ultra** | **13,4%** | tidak bisa | |
| **Parakeet Jepang** | tidak bisa | **9,4%** | **18,0%** |
| Qwen3-ASR (versi lama) | 14,9% | | 59,5% |
| Nemotron, diberi tahu bahasanya | 19,6% | | 45,0% |
| Nemotron, versi lama | 22,5% | | |
| SenseVoice | 40,6% | 81,4% | |

Kecepatan di laptop, dijalankan sendirian: Parakeet 0,05 detik per detik suara. Qwen3-ASR 0,39 saat berjalan bersama satu uji lain.

Dipotong pendek (rata-rata 2,8 detik, paling panjang 6), Parakeet Ultra salah 15,3%: sedikit lebih buruk daripada dibaca utuh, tetapi tetap lebih baik dari versi lama.

**Memilih bahasa.** Pada ucapan Inggris, Parakeet Jepang nyaris diam; pada ucapan Jepang, Parakeet Ultra menulis tersendat. Jumlah huruf per detik sudah cukup untuk membedakannya, jadi tidak perlu model pengenal bahasa.

## Waktu di OPPO Find X9

Dihitung sejak ucapannya selesai dipotong. Suara dari berkas, berjalan sesuai waktu nyata.

| | Versi lama | Versi baru |
| --- | --- | --- |
| Terjemahan mulai tampil | sementara, lalu berubah-ubah | 0,4–0,9 detik |
| Terjemahan lengkap | 4,7–6,7 detik | 0,6–1,8 detik |

YouTube sungguhan, 20 ucapan berturut-turut, video berputar di depan: mulai tampil 1,0 detik dan lengkap 1,5 detik (median), 90% lengkap di bawah 2,8 detik. Lebih lambat dari uji berkas karena YouTube ikut memakai CPU.

Mode Teks di manga Pixiv (HP yang sama): terjemahan pertama 0,95–1,3 detik untuk 5–11 balon, sebelumnya 3,1–3,5 detik.

## Yang masih salah

- Satu ucapan bisa dibaca model yang keliru tepat saat bahasa videonya berganti.
- Kalimat Jepang yang terpotong di tengah kehilangan subjek atau kata kerjanya.
- Salah dengar nama orang tidak diperbaiki oleh Gemma.

## Berkas model

Dari https://github.com/k2-fsa/sherpa-onnx/releases/tag/asr-models: `sherpa-onnx-nemo-parakeet-tdt-0.6b-ultra-int8` ke folder `parakeet`, dan `sherpa-onnx-nemo-parakeet-tdt_ctc-0.6b-ja-35000-int8` ke folder `parakeet-ja`.

| Berkas | Ukuran | SHA-256 |
| --- | --- | --- |
| parakeet/decoder.int8.onnx | 11.8 MB | `1fab98fe6c12aded87d2da66272cc9e148d0a0044ce3850a12fe56302ec4a922` |
| parakeet/encoder.int8.onnx | 42.5 MB | `8acac1919699fbb0e1d10bb60fd502e41929e3850c739534cbc5a6a451720c22` |
| parakeet/encoder.int8.weights | 610.9 MB | `db43529de7127784ec7caddc94e1fe59bedd9571ac27efbd249d6ffb14e9b53d` |
| parakeet/joiner.int8.onnx | 6.4 MB | `8a71aaccfdba3d451775507a889afd2257d2e754463fd81095a8c8f290f924c2` |
| parakeet/tokens.txt | 0.1 MB | `d58544679ea4bc6ac563d1f545eb7d474bd6cfa467f0a6e2c1dc1c7d37e3c35d` |
| parakeet-ja/model.int8.onnx | 42.6 MB | `ad70db6a3d5d5230e1df68eb39fd99e95c137748f50a74a5cfafd85f27b29c59` |
| parakeet-ja/model.int8.weights | 613.1 MB | `36429f0c57f3db246a5eadb4684aa4bf3bda0a3cb8779e467e677cbc62703412` |
| parakeet-ja/tokens.txt | 0.0 MB | `732f64c53909f2620c713f4106b487d92e6f54a6915b3cd3d1dbd32f9f4f392a` |

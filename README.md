# Auto Translate

Aplikasi Android yang menerjemahkan apa pun di layar HP, langsung di tempatnya, tanpa langganan dan tanpa mengirim isi layar ke internet.

- **Mode Teks:** panggil dari web, aplikasi, gambar, atau manga. Terjemahannya menimpa teks asli, lalu tekan Back untuk lanjut membaca.
- **Mode Caption:** subtitle terjemahan melayang untuk video yang tidak punya CC.

**Status: tahap uji.** Yang ada sekarang baru aplikasi pengukur untuk membuktikan bahwa idenya jalan. Kedua mode di atas belum bisa dipakai.

- [Rancangan](docs/SPEC.md)
- [Hasil uji di HP asli](docs/UJI_TAHAP_0.md)

## Membangun dari kode

Butuh Android SDK 37 dan JDK 21.

```bash
bash scripts/pustaka.sh          # mengunduh sherpa-onnx dan memeriksa checksum-nya
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

Model AI (sekitar 4 GB) belum diunduh otomatis. Daftar, sumber, dan checksum-nya ada di [hasil uji](docs/UJI_TAHAP_0.md#model).

## Pihak ketiga

sherpa-onnx, LiteRT-LM, Gemma 4 E2B, dan Qwen3-ASR (Apache-2.0), Nemotron 3.5 ASR (OpenMDW-1.1), serta Google ML Kit.

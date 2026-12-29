# Ngeh

Biar langsung ngeh. Aplikasi Android yang menerjemahkan apa pun di layar HP, langsung di tempatnya, tanpa langganan dan tanpa mengirim isi layar ke internet.

- **Mode Teks:** ketuk gelembung melayang di web, aplikasi, gambar, atau manga. Terjemahannya menimpa teks asli, lalu tekan Back untuk lanjut membaca.
- **Mode Caption:** subtitle terjemahan melayang untuk video yang tidak punya CC.

**Status: dipakai sendiri dulu.** Kedua mode sudah jalan di OPPO Find X9 (Android 17). Model AI masih harus dipasang manual.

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

sherpa-onnx, LiteRT-LM, Gemma 4 E2B, Qwen3-ASR, comic-text-and-bubble-detector, dan manga-ocr 2025 (Apache-2.0), ONNX Runtime dan Silero VAD (MIT), Parakeet TDT 0.6B Ultra dan Parakeet TDT-CTC 0.6B Jepang dari NVIDIA (CC BY 4.0), serta Google ML Kit.

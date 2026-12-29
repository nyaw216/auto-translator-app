# Gotcha

Aplikasi Android yang menerjemahkan apa pun di layar HP, langsung di tempatnya, tanpa langganan dan tanpa mengirim isi layar ke internet.

- **Mode Teks:** ketuk gelembung melayang di web, aplikasi, gambar, atau manga. Terjemahannya menimpa teks asli, lalu tekan Back untuk lanjut membaca.
- **Terjemahkan teks:** blok teks di aplikasi mana pun, atau ketik sendiri. Hasilnya bisa disalin, didengarkan, atau langsung menggantikan teks aslinya.
- **Mode Caption:** tahan gelembung yang sama untuk subtitle terjemahan di video yang tidak punya CC.

Hasilnya bisa bahasa Indonesia atau Inggris. Semuanya diolah di HP.

**Status: dipakai sendiri dulu.** Kedua mode sudah jalan di OPPO Find X9 (Android 17). Model AI masih harus dipasang manual.

- [Rancangan](docs/SPEC.md)
- [Hasil uji di HP asli](docs/UJI_TAHAP_0.md)
- [Hasil uji caption](docs/UJI_CAPTION.md)

## Membangun dari kode

Butuh Android SDK 37 dan JDK 21.

```bash
bash scripts/pustaka.sh          # mengunduh sherpa-onnx dan memeriksa checksum-nya
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

Model AI (sekitar 4,6 GB) belum diunduh otomatis. Daftar, sumber, dan checksum-nya ada di [hasil uji](docs/UJI_TAHAP_0.md#model).

## Pihak ketiga

sherpa-onnx, LiteRT-LM, Gemma 4 (E4B dan E2B), Cohere Transcribe 2.0 nano, comic-text-and-bubble-detector, manga-ocr 2025, dan PP-OCRv5 eslav (Apache-2.0), ONNX Runtime dan Silero VAD (MIT), serta Google ML Kit.

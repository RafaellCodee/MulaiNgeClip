# MulaiNgeClip — Local Auto-Clip Video Studio

Studio pemotong video vertikal otomatis **100% lokal** dengan **Frontend React (Vite)** dan **Backend Node.js (0 dependensi npm eksternal)**. Dirancang agar bisa langsung dijalankan di **Laptop (Windows / macOS / Linux)** maupun **Termux (Android)**.

## Fitur Utama
- **Sumber Video:** Link YouTube (dengan deteksi Heatmap *Most Replayed* & partial download) atau upload file MP4 lokal (streaming langsung ke disk, hemat RAM).
- **9 Mode Layout & Multi-Rasio:** `9:16`, `4:5`, `2:3`, `1:1`, `16:9` dengan mode *Face Track*, *Auto Split 1/2/3+*, *Gameplay 4:3 + Facecam*, *Bar Putih Viral*, *Split Podcast*, *Blur BG*, dll.
- **Subtitle Karaoke `.ass`:** Preset gaya caption 1-klik, 9 font lokal, kalibrasi waktu (`ms`), dan editor teks subtitle.
- **Judul, Watermark & Anti-Copyright:** Live preview canvas yang bisa digeser (*drag & drop*), logo PNG, stiker emoji, watermark melayang/memantul, dan *Micro-Zoom Guard*.
- **Audio & AI Helper:** BGM lokal, normalisasi suara, Auto SFX, serta generator Hook & Caption memakai **Google Gemini API** atau **Ollama lokal**.
- **Batch Multi-Clip + Live Progress (SSE):** Render 1 klip atau hingga 15 klip berurutan dengan progress bar real-time.

---

## Cara Menjalankan di Laptop (Windows / macOS / Linux)

Pastikan sudah terinstall: **Node.js (>=18)**, **FFmpeg**, dan **yt-dlp**.

```bash
# 1. Masuk ke folder projek
cd MulaiNgeClip

# 2. Jalankan langsung (frontend React sudah ter-build di client/dist)
npm start
```
Buka browser ke: **http://localhost:3000**

> Di Windows, kamu juga bisa klik dua kali file `start-laptop.bat`.

### Mode Development React (Hot Reload)
Jika ingin mengedit tampilan React dengan live reload:
```bash
# Terminal 1 (Backend API)
npm run dev:server

# Terminal 2 (Frontend React Vite di port 5173, otomatis proxy ke port 3000)
npm run dev:client
```
Setelah selesai mengedit React, jalankan `npm run build` agar hasil build masuk ke `client/dist` (siap jalan di laptop maupun Termux).

---

## Cara Menjalankan di Termux (Android)

> **Penting:** Simpan folder `MulaiNgeClip` di direktori home Termux (`~/MulaiNgeClip`), **jangan** di `/sdcard`.

```bash
cd ~/MulaiNgeClip
chmod +x setup-termux.sh
./setup-termux.sh
npm start
```
Lalu buka Chrome di HP ke: **http://localhost:3000**

Karena `client/dist` sudah berisi hasil build statis React, Termux cukup menjalankan **1 proses `node server.js`** tanpa perlu menjalankan Vite dev server di HP.

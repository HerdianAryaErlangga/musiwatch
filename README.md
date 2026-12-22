# MusiWatch

[![ci-cd](https://github.com/HerdianAryaErlangga/musiwatch/actions/workflows/ci-cd.yml/badge.svg)](https://github.com/HerdianAryaErlangga/musiwatch/actions/workflows/ci-cd.yml)

API pemantauan stasiun dan pengukuran (FastAPI + PostgreSQL) dengan autentikasi JWT, sinkronisasi offline-first,
observabilitas, dan pipeline CI/CD (GitHub Actions, staging kind, rollback).

## Menjalankan dari nol
1. Prasyarat: Git, Docker (Desktop atau Engine) dengan Compose v2, Python 3.12, OpenSSL, [mkcert](https://github.com/FiloSottile/mkcert).
   Untuk latihan Kubernetes lokal tambahkan kind v0.31+ dan kubectl. Pengguna Windows memakai Git Bash.
2. `git clone https://github.com/HerdianAryaErlangga/musiwatch.git && cd musiwatch`
3. `cp deploy/.env.example deploy/.env`, lalu ganti `DB_PASSWORD` dengan kata sandi acak. Jangan commit file ini.
4. `scripts/gen_keys.sh` (kunci JWT) dan `scripts/gen_certs.sh` (sertifikat TLS lokal).
5. `docker compose -f deploy/docker-compose.yml up -d --build`
6. `scripts/apply_users.sh` untuk membuat tabel `users` (skrip init Postgres hanya jalan pada volume kosong).
7. Cek: `scripts/login.sh` untuk mendapat token, dan `/health/ready` harus mengembalikan `{"status":"ready"}`.

## Pengujian
- `cd api && pip install -r requirements.txt -r requirements-dev.txt`
- Siapkan database dengan skema `api/db/001_init.sql`, lalu
  `DATABASE_URL=postgresql://musiwatch:<password>@localhost:5432/musiwatch pytest -q`
- Lint: `ruff check api`

## CI/CD
Workflow `.github/workflows/ci-cd.yml`:
1. **test** (PR dan push): ruff dan pytest dengan Postgres sebagai service.
2. **build** (hanya push): build image, pindai Grype (gagal bila ada kerentanan critical yang sudah punya perbaikan),
   lalu push ke GHCR dengan tag SHA commit beserta SBOM dan provenance.
3. **staging** (setelah build): kind sementara, deploy image yang sama, smoke test (`/health/ready` 200,
   `/v1/stations` tanpa token 401).

Semua action dikunci ke SHA commit. Dependabot mengusulkan pembaruan action dan pustaka tiap minggu.
Image: `ghcr.io/herdianaryaerlangga/musiwatch-api:<sha-commit>`.

## Deployment dan rollback
Lihat [docs/RELEASING.md](docs/RELEASING.md). Latihan rollback lokal (butuh Docker dan kind): `scripts/rollback_demo.sh`.
Hasil latihan ada di `docs/p5_rollback_log.txt`: versi rusak membuat rollout macet, pod lama tetap melayani,
dan `kubectl rollout undo` memulihkan layanan.

## Dokumen lain
- [CHANGELOG.md](CHANGELOG.md): riwayat versi
- [docs/P5.md](docs/P5.md): lembar kerja praktik 5, berisi bukti run, rollback, dan gate rantai pasok

## Kendala umum
- **Windows:** jalankan skrip `.sh` dari Git Bash, bukan PowerShell. Bila skrip gagal karena akhir baris CRLF:
  `sed -i 's/\r$//' scripts/*.sh`
- **curl di Windows (Schannel)** menolak sertifikat mkcert dengan pesan `revocation status is unknown`: tambahkan
  `ssl-no-revoke` pada berkas `~/.curlrc`. Pengaturan ini hanya untuk pengembangan lokal.
- **Emulator Android** memakai `10.0.2.2` untuk mengakses laptop, dan harus mempercayai Root CA mkcert:
  1. `adb push "$(mkcert -CAROOT)/rootCA.pem" /sdcard/Download/rootCA.crt`
  2. Di emulator: Settings, Security, Install a certificate, CA certificate, lalu pilih berkas tadi (nama menu dapat berbeda antarversi Android).
  3. Build debug mempercayai CA pengguna lewat `network_security_config.xml`; lihat juga `android/README.md`.
- Image GHCR harus berhuruf kecil; workflow menghitungnya otomatis dari pemilik repositori.
- Skrip init Postgres hanya berjalan pada volume kosong; untuk volume lama jalankan `scripts/apply_users.sh`.
  Hanya `001_init.sql` dan `002_users.sql` di `api/db/` yang dijalankan otomatis; skrip eksperimen P4b ada di
  `api/db/experiments/` dan dijalankan manual (lihat `scripts/run_experiments.md`).
- Python 3.14 belum dijamin cocok dengan `psycopg-binary==3.2.3`; gunakan Python 3.12.
- `deploy/.env`, `deploy/secrets/`, dan `deploy/certs/` dibuat lokal dan tidak ada di repositori.

## Pengujian dan Validasi README

### Informasi Pengujian

- Metode: Review dokumentasi dan validasi bukti pengujian otomatis CI/CD.
- Tanggal: 22 Desember 2026.

### Hasil Pengujian

| No. | Skenario Pengujian | Hasil | Keterangan |
|---|---|---|---|
| 1 | Pemeriksaan petunjuk instalasi pada README | Sesuai | README menjelaskan prasyarat, konfigurasi, dan langkah menjalankan aplikasi. |
| 2 | Pemeriksaan konfigurasi lingkungan | Sesuai | Tersedia `.env.example` sebagai contoh konfigurasi. |
| 3 | Pengujian lint menggunakan Ruff | Lulus | Tercatat dalam pipeline CI/CD. |
| 4 | Pengujian otomatis menggunakan Pytest | Lulus | Job test berhasil pada pipeline utama. |
| 5 | Pengujian endpoint `/health/ready` | Lulus | Smoke test staging memeriksa respons HTTP 200. |
| 6 | Pengujian autentikasi `/v1/stations` | Lulus | Smoke test memeriksa respons HTTP 401 tanpa token. |
| 7 | Simulasi kegagalan pipeline | Lulus | Pipeline menghentikan proses ketika pengujian gagal. |
| 8 | Simulasi rollback aplikasi | Lulus | Versi aplikasi sebelumnya berhasil dipulihkan. |

### Kendala dan Perbaikan

1. **Inisialisasi database menggunakan Docker Compose**

   Kendala: Konfigurasi Docker Compose memasang seluruh folder `api/db` ke direktori inisialisasi PostgreSQL. Akibatnya, seluruh file SQL berpotensi dijalankan secara otomatis ketika database pertama kali dibuat, termasuk file pengisian data awal sebanyak 300.000 baris dan file analisis query. Hal ini dapat menyebabkan database langsung terisi data dalam jumlah besar serta indeks yang dibutuhkan belum terbentuk.

   Perbaikan: Memisahkan file SQL berdasarkan fungsi dan mengatur agar hanya file inisialisasi yang diperlukan dijalankan secara otomatis. File seed data dan analisis query dijalankan secara terpisah sesuai kebutuhan.

2. **Ketidakcocokan versi Python**

   Kendala: Python versi 3.14 berpotensi tidak kompatibel dengan dependensi `psycopg-binary==3.2.3`, sehingga instalasi dependensi dan pengujian pytest dapat mengalami kegagalan.

   Perbaikan: Menetapkan Python versi 3.12 sebagai versi yang direkomendasikan dalam README agar kompatibilitas dependensi lebih terjaga.

3. **Eksekusi skrip pada Windows**

   Kendala: Beberapa skrip berekstensi `.sh` dan proses pengelolaan sertifikat mkcert tidak dapat dijalankan langsung melalui PowerShell. Selain itu, format akhir baris CRLF dapat menyebabkan kesalahan ketika skrip dijalankan pada lingkungan Linux atau Git Bash.

   Perbaikan: Menambahkan Git Bash sebagai lingkungan yang direkomendasikan untuk pengguna Windows serta memberikan langkah normalisasi akhir baris menggunakan perintah `sed -i 's/\r$//' scripts/*.sh`.

4. **Masalah verifikasi sertifikat HTTPS pada Windows**

   Kendala: Curl pada Windows yang menggunakan Schannel dapat menolak sertifikat mkcert dengan pesan kesalahan `revocation status is unknown`.

   Perbaikan: Menambahkan opsi `ssl-no-revoke` pada konfigurasi `~/.curlrc` agar pemeriksaan status pencabutan sertifikat tidak menghalangi pengujian lokal. Pengaturan ini hanya digunakan untuk lingkungan pengembangan lokal.

5. **Root CA mkcert belum terpasang pada emulator Android**

   Kendala: Aplikasi Android tidak dapat mengakses layanan HTTPS lokal karena sertifikat Root CA yang dibuat menggunakan mkcert belum dipercaya oleh emulator.

   Perbaikan: Menambahkan langkah instalasi Root CA mkcert pada emulator Android ke dalam dokumentasi README agar koneksi HTTPS lokal dapat diverifikasi.

6. **Ketidaksesuaian perintah Python pada skrip**

   Kendala: Beberapa skrip menggunakan perintah `python`, sedangkan pada sebagian lingkungan Linux dan macOS hanya tersedia perintah `python3`. Kondisi ini dapat menyebabkan skrip gagal dijalankan.

   Perbaikan: Menyesuaikan skrip agar menggunakan perintah Python yang sesuai dengan lingkungan sistem atau menyediakan pemeriksaan ketersediaan interpreter sebelum menjalankan skrip.

### Kesimpulan

Berdasarkan pemeriksaan dokumentasi dan bukti pipeline CI/CD, petunjuk penggunaan MusiWatch telah menjelaskan kebutuhan perangkat lunak, konfigurasi lingkungan, proses menjalankan aplikasi, dan pengujian API. Pipeline juga telah memiliki bukti pengujian berhasil, simulasi kegagalan, serta pemulihan melalui rollback.


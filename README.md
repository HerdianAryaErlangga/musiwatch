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
- Image GHCR harus berhuruf kecil; workflow menghitungnya otomatis dari pemilik repositori.
- Emulator Android memakai `10.0.2.2` untuk mengakses laptop (lihat `android/README.md`).
- Skrip init Postgres hanya berjalan pada volume kosong; untuk volume lama jalankan `scripts/apply_users.sh`.
- `deploy/.env`, `deploy/secrets/`, dan `deploy/certs/` dibuat lokal dan tidak ada di repositori.

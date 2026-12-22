# Changelog

Format: versi, tanggal, lalu Added / Changed / Fixed. Versi mengikuti Semantic Versioning.

## [0.5.0] - 2026-12-22
### Added
- Pipeline CI/CD (GitHub Actions): test (ruff + pytest dengan Postgres), build image bertag SHA commit, staging sementara di kind dengan smoke test.
- Gate rantai pasok: pemindaian Grype sebelum push (gagal bila ada kerentanan critical yang sudah punya perbaikan); image membawa SBOM dan provenance.
- `.github/dependabot.yml`: pembaruan mingguan untuk GitHub Actions dan pustaka Python.
- `scripts/rollback_demo.sh`: latihan rollback di kind lokal.
- Dokumentasi: `docs/P5.md`, `docs/RELEASING.md`, README, dan `docs/p5_rollback_log.txt` (bukti latihan rollback).
- README: bagian "Pengujian dan Validasi README" (hasil pengujian dan kendala beserta perbaikannya), badge status CI, dan catatan kendala Windows serta emulator Android.
### Changed
- Semua action dikunci ke SHA commit penuh (versi dicatat di komentar); izin token per job; `persist-credentials: false`.
- Staging memakai 2 replika dan request resource kecil agar muat di runner 2 vCPU.
- Nama image dihitung huruf kecil otomatis (GHCR menolak huruf besar).
- `api/ruff.toml` menulis himpunan aturan secara eksplisit.
- Skrip eksperimen P4b (`seed_300k.sql`, `e2_create_index.sql`, `explain_one_day.sql`) dipindah ke `api/db/experiments/` agar tidak ikut dijalankan otomatis oleh Postgres saat volume pertama dibuat; `scripts/run_experiments.md` disesuaikan.
### Fixed
- PyJWT dinaikkan dari 2.9.0 ke 2.14.0 setelah gate Grype menolak 2.9.0 (PR #12).
- Impor `Depends` yang tidak terpakai di `auth.py` dihapus (ruff F401).

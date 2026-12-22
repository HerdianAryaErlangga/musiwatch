# Prosedur Rilis

## Langkah rilis
1. Pastikan `main` hijau di CI (test, build, staging) dan tidak ada PR Dependabot critical yang menunggu.
2. Perbarui `CHANGELOG.md` (versi, tanggal, Added/Changed/Fixed) lewat PR; PR harus lolos job test.
3. Setelah PR digabung: `git checkout main && git pull`, lalu `git tag vX.Y.Z && git push --tags`.
4. Amati run untuk tag itu di tab Actions sampai test, build, dan staging hijau. Catat SHA commit; itulah tag image di GHCR.
5. Periksa paket `musiwatch-api` di GHCR: tag SHA ada, dan dua versi untagged (SBOM, provenance) ikut terdorong.
6. Pastikan SBOM terbaca dan memuat versi pustaka yang diharapkan: `python scripts/sbom_ghcr.py <sha-commit>` (hanya butuh Python; untuk package privat set `GHCR_USER` dan `GHCR_TOKEN`).
7. Pindahkan tag tugas `p5-final` ke commit rilis yang hijau: `git tag -f p5-final && git push -f origin p5-final`, lalu cek dengan `git ls-remote --tags origin p5-final`. Tag harus menunjuk commit yang memuat dokumen terbaru.

## Kriteria lulus staging
- Job test hijau (ruff dan seluruh pytest).
- Gate Grype lulus: tidak ada kerentanan critical yang sudah punya perbaikan.
- `/health/ready` mengembalikan 200 dan `/v1/stations` tanpa token mengembalikan 401 (smoke test hijau).
- `rollout status` untuk `db` dan `musiwatch-api` selesai < 180 detik.

## Prosedur rollback
- Kubernetes: `kubectl rollout undo deployment/musiwatch-api`, verifikasi dengan `kubectl rollout status deployment/musiwatch-api`
  dan `kubectl rollout history deployment/musiwatch-api`, lalu ulangi smoke test (`/health/ready` 200, `/v1/stations` tanpa token 401).
- Untuk kembali ke versi tertentu: `kubectl set image deployment/musiwatch-api api=ghcr.io/<owner>/musiwatch-api:<sha-lama>`.
- Waktu pemulihan terukur saat latihan (`scripts/rollback_demo.sh`): 0 detik (dibulatkan; pod versi lama tidak pernah dihentikan selama versi baru macet).

## Simulasi kegagalan pipeline (tanpa menyentuh main)
- Gagal di test: buat branch uji, ubah satu assert di `api/tests`, push, lalu buka PR dan jangan di-merge. Job build dan staging harus *skipped*.
- Gagal di smoke test: buat branch uji, ubah ekspektasi smoke test di workflow, lalu push tag `v0.0.x-uji-...` pada commit itu (staging hanya jalan pada push main atau tag `v*`). Hapus tag dan branch uji setelah run tercatat: `git push origin --delete <tag> <branch>`.
- Run yang gagal tetap tersimpan di tab Actions sebagai bukti; yang dihapus hanya tag dan branchnya.

## Catatan Windows
Jalankan skrip dari Git Bash; bila gagal karena CRLF: `sed -i 's/\r$//' scripts/*.sh`. Lihat bagian Kendala umum di README.

## Aturan migrasi database
- Expand-contract; tidak ada perubahan merusak (hapus, ganti nama, ubah tipe kolom) dalam satu rilis.
- Rilis N hanya menambah (kolom/tabel nullable atau berdefault) sehingga kode versi N-1 tetap berjalan di skema baru.
- Penghapusan elemen lama dilakukan di rilis berikutnya, setelah tidak ada kode yang memakainya.
- Skrip migrasi harus idempoten dan ditinjau lewat PR; tidak ada migrasi manual di produksi tanpa dicatat di CHANGELOG.
- Skema `001_init.sql` dan `002_users.sql` hanya berjalan pada volume database kosong; untuk database yang sudah ada gunakan `scripts/apply_users.sh`.

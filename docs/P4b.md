# Lembar Kerja Praktik 4b - Observability dan Uji Beban (P4.2)

Nama/NIM: (salin dari baris yang sama di docs/P3.md)            Tag Git: p4b-final

## 1. Bukti observability

**Log JSON dengan `rid` yang sama dengan header respons.** Tiga permintaan dikirim ke API lewat Caddy (`https://localhost:8443`). Untuk tiap permintaan, header `X-Request-Id` pada respons dicocokkan dengan baris log JSON API yang memuat `rid` yang sama (bukti mentah: `docs/p4b_log.txt`).

| Permintaan | Status | `X-Request-Id` (header) | Baris log JSON |
|---|---|---|---|
| `GET /health/live` | 200 | `6a8d5116-43f8-4fdd-8e4b-87ae1a125e9c` | `{"rid": "6a8d5116-43f8-4fdd-8e4b-87ae1a125e9c", "method": "GET", "path": "/health/live", "status": 200, "duration_ms": 0.9}` |
| `GET /health/ready` | 200 | `97ae1703-8a59-4a15-8f69-67e9bcdafad4` | `{"rid": "97ae1703-8a59-4a15-8f69-67e9bcdafad4", "method": "GET", "path": "/health/ready", "status": 200, "duration_ms": 29.6}` |
| `GET /v1/stations` (tanpa token) | 401 | `6d9c25fb-10cf-40d0-82fe-4829c50250a9` | `{"rid": "6d9c25fb-10cf-40d0-82fe-4829c50250a9", "method": "GET", "path": "/v1/stations", "status": 401, "duration_ms": 11.3}` |

Permintaan ketiga sengaja tanpa token: log mencatat status 401, sehingga penolakan oleh kontrol keamanan Praktik 4a ikut terlihat di observability.

**Dasbor RED di Grafana** (tiga panel: Rate per endpoint, Error ratio, p95 latency per endpoint), rentang waktu 06:35 sampai 07:05 yang mencakup E1 sampai E3:

![Tiga panel RED di Grafana](img/p4b_01_grafana_red.png)

Waktu tiap eksperimen (waktu selesai dari penanda waktu file hasil, waktu mulai dihitung mundur 4 menit 30 detik sesuai durasi skenario k6):

| Eksperimen | Mulai (perkiraan) | Selesai |
|---|---|---|
| E1 | 06:41:15 | 06:45:45 |
| E2 | 06:48:26 | 06:52:56 |
| E3 | 06:57:39 | 07:02:09 |

Ketiga gelombang beban terlihat pada panel Rate. Ekspor dasbor: `docs/p4b_dashboard.json`.

**Catatan pembacaan panel p95.** (TODO: isi setelah memeriksa bucket histogram di Prometheus. Dugaan: bucket bawaan instrumentator berakhir di 1 detik, sehingga panel p95 tidak dapat menampilkan nilai di atas 1 detik dan p95 E1 yang sebenarnya, 6659,2 ms, hanya terbaca dari k6. Tulis hasilnya dengan jujur, termasuk bila dugaan ini ternyata salah.)

## 2. Tabel eksperimen

**Kondisi uji.** Tabel `measurements` berisi 300.000 baris sintetis pada 500 stasiun. Beban k6: naik ke 20 pengguna virtual dalam 1 menit, bertahan 3 menit, turun dalam 30 detik, dengan jeda 1 detik per iterasi. Endpoint: `GET /v1/stations/{id}/summary?days=30` pada lima stasiun acak. Threshold: p95 di bawah 800 ms dan laju gagal di bawah 1%. Satu permintaan versi awal menjalankan 30 query (satu per hari).

| Eksperimen | Throughput | p50 | p95 | p99 | Error rate | CPU DB | Threshold k6 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| E1 N+1, tanpa indeks | 2,84 req/s (770 permintaan) | 5354,8 ms | 6659,2 ms | 7463,5 ms | 0,00% | tidak tercatat | GAGAL |
| E2 dengan indeks | 15,45 req/s (4182 permintaan) | 36,6 ms | 344,2 ms | 995,3 ms | 0,00% | median 29,8% (puncak 39,65%) | LULUS |
| E3 satu query GROUP BY | 16,58 req/s (4484 permintaan) | 7,4 ms | 12,0 ms | 19,3 ms | 0,00% | median 1,8% (puncak 8,42%) | LULUS |

Catatan tabel:

- CPU DB berasal dari `docker stats --no-stream` yang diambil tiap 30 detik, 8 sampel per eksperimen (`docs/p4b_cpu_e2.txt`, `docs/p4b_cpu_e3.txt`). Jumlah sampel kecil sehingga hanya memberi gambaran kasar.
- CPU DB pada E1 tidak tercatat saat eksperimen dijalankan, sehingga kolom itu tidak diisi. Beban database pada E1 ditunjukkan oleh rencana eksekusi dan latency k6 pada bagian 3.
- Setiap eksperimen dijalankan satu kali, tanpa pengulangan.
- Ringkasan k6 lengkap per eksperimen ada di `docs/p4b_e1.txt`, `docs/p4b_e2.txt`, dan `docs/p4b_e3.txt`.

## 3. Diagnosis

**Di mana waktu habis pada E1.** Rencana eksekusi satu query hari (`docs/p4b_explain_e1.txt`) memakai *Parallel Seq Scan* pada tabel `measurements` dengan `Execution Time` 40,593 ms. Tanpa indeks, setiap query membaca seluruh tabel. Karena satu permintaan `summary?days=30` menjalankan 30 query, waktu eksekusi database saja kira-kira 30 x 40,6 ms = 1,2 detik per permintaan, itupun bila berjalan sendirian. Median yang terukur jauh lebih besar (5354,8 ms) dengan 20 pengguna virtual bersamaan. Dugaan saya, belum diukur: query-query itu saling berebut CPU database sehingga antre. Throughput juga turun menjadi 2,84 req/s karena tiap pengguna virtual tertahan beberapa detik per permintaan, dan threshold p95 di bawah 800 ms tidak terpenuhi (p95 6659,2 ms).

**Mengapa E2 memperbaiki.** Indeks `idx_meas_station_time` (`station_id`, `measured_at DESC`) membuat query satu hari memakai *Index Scan* dengan `Execution Time` 0,548 ms (`docs/p4b_explain_e2.txt`), sekitar 74 kali lebih cepat per query. Tiga puluh query kini sekitar 16 ms di sisi database. Hasilnya p50 turun dari 5354,8 ms ke 36,6 ms, p95 dari 6659,2 ms ke 344,2 ms (turun 94,8%), dan threshold menjadi LULUS.

**Mengapa E3 memperbaiki lagi.** E3 mengganti 30 query per permintaan dengan satu query `GROUP BY`. Jumlah perjalanan ke database turun dari 30 menjadi 1, dan pekerjaan database per permintaan ikut turun. p95 turun dari 344,2 ms ke 12,0 ms (turun 96,5%), p99 dari 995,3 ms ke 19,3 ms, dan CPU database (median) dari 29,8% ke 1,8%.

**Perbaikan mana paling berpengaruh.**

| Langkah | Perubahan p95 | Perubahan p50 | CPU DB (median) |
|---|---|---|---|
| E1 ke E2 (indeks) | 6659,2 menjadi 344,2 ms (-94,8%) | 5354,8 menjadi 36,6 ms (-99,3%) | tidak ada data E1 |
| E2 ke E3 (GROUP BY) | 344,2 menjadi 12,0 ms (-96,5%) | 36,6 menjadi 7,4 ms (-79,8%) | 29,8% menjadi 1,8% (sekitar -94%) |
| E1 ke E3 (keduanya) | 6659,2 menjadi 12,0 ms (-99,8%) | 5354,8 menjadi 7,4 ms (-99,9%) | tidak ada data E1 |

Indeks memberi penurunan latency absolut terbesar (sekitar 6.315 ms pada p95) dan satu-satunya yang mengubah threshold dari GAGAL menjadi LULUS. `GROUP BY` memberi penurunan terbesar pada beban database dan pada ekor latency (p99 dari 995,3 ms ke 19,3 ms). Dua perbaikan itu saling melengkapi: indeks membuat tiap query murah, `GROUP BY` mengurangi jumlah query.

**Keterbatasan.** Setiap eksperimen satu kali jalan; CPU E1 tidak tercatat; CPU database hanya 8 sampel; pengujian di laptop dengan Docker Desktop sehingga angka mutlak tidak dapat disamakan dengan lingkungan produksi.

## 4. Usulan SLO dan alert

**SLI dan SLO (usulan).**

| Hal | Usulan |
|---|---|
| SLI latency | Proporsi permintaan `GET /v1/stations/{station_id}/summary` yang selesai dalam 800 ms |
| SLO latency | 95% permintaan di bawah 800 ms (sejalan dengan threshold k6 `p(95)<800`) |
| SLI ketersediaan | Proporsi permintaan endpoint yang sama yang tidak berstatus 5xx |
| SLO ketersediaan | 99% (sejalan dengan threshold k6 laju gagal di bawah 1%) |
| Periode | Jendela bergulir 28 hari |

Pada hasil uji, E1 melanggar SLO latency (p95 6659,2 ms), sedangkan E2 dan E3 memenuhinya.

**Satu aturan alert berbasis gejala (usulan, tidak dipasang di praktik ini).** Alert dipicu oleh gejala yang dirasakan pengguna (permintaan lambat), bukan oleh penyebab seperti CPU database tinggi.

```yaml
groups:
  - name: musiwatch
    rules:
      - alert: SummaryLatencyTinggi
        expr: |
          histogram_quantile(0.95,
            sum by (le) (rate(http_request_duration_seconds_bucket{handler="/v1/stations/{station_id}/summary"}[5m]))
          ) > 0.8
        for: 5m
        labels:
          severity: page
        annotations:
          summary: "p95 latency endpoint summary di atas 800 ms selama 5 menit"
```

Alasan: p95 di atas 800 ms berarti SLO latency terlanggar, dan syarat `for: 5m` mencegah alert palsu akibat lonjakan sesaat. Catatan: batas 0,8 detik berada di antara bucket histogram bawaan, sehingga nilai kuantil di sekitar batas itu merupakan interpolasi, bukan angka presisi.

## 5. Health check

Pengujian dari luar lewat Caddy (`https://localhost:8443`) dengan menghentikan kontainer database memakai `docker compose stop db`, lalu menyalakannya kembali (`docs/p4b_health.txt`).

| Tahap | `/health/live` | `/health/ready` |
|---|---|---|
| 1. Database hidup | 200 `{"status":"alive"}` (0,097 s) | 200 `{"status":"ready"}` (0,074 s) |
| 2. Database dihentikan | **200** `{"status":"alive"}` (0,062 s) | **503** `{"status":"not-ready"}` (0,070 s) |
| 3. Database dinyalakan, 15 detik kemudian | 200 (0,078 s) | 503 (0,066 s), belum pulih |

Pemantauan setelah itu menunjukkan `/health/ready` kembali 200 tanpa me-restart API: 503 pada pukul 07:08:43 dan 07:08:48, lalu 200 pada 07:08:54. Pada saat itu `docker compose ps` menampilkan kontainer database `Up About a minute (healthy)`, jadi pemulihan terjadi sekitar satu menit lebih setelah database dinyalakan (perkiraan dari status kontainer, bukan pengukuran presisi). Penyebab jeda itu belum saya verifikasi; dugaan saya kumpulan koneksi menyambung ulang secara bertahap.

**Mengapa `live` tetap 200.** `/health/live` sengaja tidak memeriksa database. Ia menjawab apakah proses API hidup. Bila `live` ikut memeriksa database, Kubernetes akan me-restart kontainer API yang sebenarnya sehat hanya karena database mati, dan itu tidak memperbaiki apa pun. `/health/ready` menjawab apakah API siap melayani permintaan; saat database mati ia mengembalikan 503 sehingga instance dikeluarkan dari trafik tanpa di-restart.

## Sumber dan bantuan (termasuk AI generatif)

- Modul Praktikum FSK4110 Komputasi Bergerak dan Awan, Revisi 2 (Praktik 4b).
- Paket kode dosen `musiwatch-praktikum-fsk4110-revisi2.zip`, folder `p4b-observability` (TODO: sebutkan file yang benar-benar dipakai, misalnya `seed_300k.sql`, `explain_one_day.sql`, `e2_create_index.sql`, `loadtest/summary.js`, dan versi `SUMMARY_MODE=groupby`).
- Bantuan AI generatif: Claude (Anthropic) dipakai untuk memandu langkah eksperimen, membaca hasil, menghitung persentase, dan menyusun draf teks lembar kerja ini. Draf kemudian diperiksa dan disesuaikan oleh penulis. Semua pengukuran dijalankan sendiri di laptop penulis.

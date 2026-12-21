# Lembar Kerja Praktik 4a - Keamanan (P4.1)

Nama/NIM: (salin dari baris yang sama di docs/P3.md)            Tag Git: p4a-final

## 1. Threat model STRIDE

Dua endpoint yang dianalisis: `POST /v1/sync/push` dan `GET /v1/stations/{id}/measurements`. Aktor penyerang yang diasumsikan: petugas wilayah lain yang punya akun sah, pihak yang menyadap jaringan, dan pihak tanpa akun.

| Kategori | Ancaman | Endpoint | Kontrol yang diterapkan | Bukti |
|---|---|---|---|---|
| Spoofing | Penyerang memalsukan token (`alg=none`, token kedaluwarsa, atau token untuk audiens lain) agar dianggap petugas sah | keduanya | Token JWT RS256 diverifikasi dengan kunci publik; `exp`, `iss`, dan `aud` wajib cocok; permintaan tanpa token ditolak 401 | `test_tanpa_token_401`, `test_alg_none_ditolak`, `test_audiens_salah_ditolak`, `test_token_kedaluwarsa_ditolak` |
| Tampering | Petugas mengubah atau menimpa data pengukuran milik wilayah lain, atau dua perangkat saling menimpa data tanpa sadar | push | Otorisasi wilayah: item di luar wilayah pengguna dijawab `forbidden`; pembaruan memakai `base_version` sehingga pembaruan basi dijawab `conflict`, bukan menimpa; batasan CHECK di database (pH 0 sampai 14, kekeruhan tidak negatif) | `test_push_wilayah_lain_ditolak`; hasil `conflict` pada `scripts/test_sync.sh` (Praktik 3) |
| Repudiation | Petugas menyangkal telah mengirim sebuah pengukuran | push | `officer_id` diisi dari klaim `sub` pada token (bukan dari isi permintaan), sehingga setiap baris tercatat atas identitas yang terautentikasi; log akses terstruktur dengan `rid` ditambahkan di Praktik 4b. Kontrol ini terbatas: belum ada log audit khusus | Bukti kode: `api/app/sync.py` baris 22 (field `officer_id` pada isi permintaan diabaikan) dan baris 52 (`INSERT` menyimpan `user["sub"]`, klaim dari token) |
| Information disclosure | Petugas wilayah lain membaca pengukuran (BOLA); penyadap membaca lalu lintas atau token | keduanya | Pemeriksaan wilayah sebelum data dikembalikan (403); `pull` untuk non-admin difilter per wilayah; TLS di depan API; `Cache-Control: private`; endpoint `/metrics` dijawab 404 oleh Caddy | `test_wilayah_lain_403`, `test_wilayah_sendiri_200`; bukti TLS pada bagian 3 |
| Denial of service | Banjir permintaan, atau satu permintaan push dengan jumlah perubahan sangat besar yang menahan database | push | Batas 500 perubahan per batch dan batas `limit` 500 pada daftar dan pull; kumpulan koneksi database dibatasi 10. Catatan: belum ada pembatasan laju (rate limiting), dan advisory lock pada push dapat menjadi titik antre | validasi batch pada `sync.py` (batas 500) |
| Elevation of privilege | Petugas mengubah klaim `role` menjadi `admin` agar dapat membaca semua wilayah | keduanya | Klaim ada di dalam token bertanda tangan RS256; tanpa kunci privat klaim tidak dapat diubah. Kunci privat tidak ada di repositori (bagian 4). Admin ditentukan dari tabel `users`, bukan dari isi permintaan | `test_alg_none_ditolak` (token palsu tanpa tanda tangan ditolak) |

## 2. Hasil pytest

Tujuh uji pada `api/tests/test_security.py` dijalankan dengan `pytest -q`:

| Uji | Yang dibuktikan |
|---|---|
| `test_tanpa_token_401` | Akses tanpa token ditolak |
| `test_wilayah_lain_403` | Petugas ilir-barat tidak dapat membaca stasiun seberang-ulu |
| `test_wilayah_sendiri_200` | Akses ke wilayah sendiri tetap berhasil (kontrol positif) |
| `test_alg_none_ditolak` | Token dengan `alg=none` ditolak |
| `test_audiens_salah_ditolak` | Token untuk audiens lain ditolak |
| `test_token_kedaluwarsa_ditolak` | Token kedaluwarsa ditolak |
| `test_push_wilayah_lain_ditolak` | Push ke stasiun wilayah lain dijawab `forbidden` |

**Sebelum perbaikan** (`docs/p4a_pytest_before.txt`):

```
ImportError while loading conftest 'C:\Users\asus\Documents\musiwatch-before\api\tests\conftest.py'.
tests\conftest.py:28: in <module>
    from app.auth import AUD, ISS, PRIVATE_KEY  # noqa: E402
E   ModuleNotFoundError: No module named 'app.auth'
```

(TODO: tulis satu atau dua kalimat dari output di atas: berapa uji yang gagal dan mengapa, misalnya karena endpoint belum meminta token.)

**Sesudah perbaikan** (`docs/p4a_pytest_after.txt`):

```
.......                                                                  [100%]
============================== warnings summary ===============================
.venv312\Lib\site-packages\starlette\testclient.py:40
  C:\Users\asus\Documents\musiwatch\api\.venv312\Lib\site-packages\starlette\testclient.py:40: DeprecationWarning: The anyio.abc.BlockingPortal alias is deprecated, use anyio.from_thread.BlockingPortal instead.
    _PortalFactoryType = typing.Callable[[], typing.ContextManager[anyio.abc.BlockingPortal]]

-- Docs: https://docs.pytest.org/en/stable/how-to/capture-warnings.html
7 passed, 1 warning in 2.21s
```

Ketujuh uji lulus. Satu peringatan (`DeprecationWarning` dari pustaka starlette dan anyio) berasal dari pustaka pihak ketiga, bukan dari kode praktik ini.

**Uji manual terhadap API yang berjalan** (`docs/p4a_endpoint_test.txt`):

```
S  tanpa token            (401): 401
S  token acak             (401): 401
I  IB ke S-001 sendiri    (200): 200
I  IB ke S-002 (BOLA)     (403): 403
I  SU ke S-002 sendiri    (200): 200
E  push IB ke S-002 -> harus status forbidden:
{"results":[{"id":"7a3c8c36-349a-4143-883f-4a6cd29a6cce","status":"forbidden"}]}
T  push IB ke S-001 dengan officer_id palsu 'u-admin-palsu' -> harus created:
{"results":[{"id":"7a3c8c36-349a-4143-883f-4a6cd29a6cce","status":"created","version":1}]}
I  pull IB: jumlah baris per stasiun (hanya wilayah ilir-barat, nomor ganjil):
      8 "station_id":"S-001"
I  pull SU (tidak boleh ada S-001):
D  batch 501 item         (422): 422
 officer_id | station_id 
------------+------------
 u-ib-1     | S-001
(1 row)
```

(TODO: jelaskan singkat apa yang ditunjukkan keluaran di atas.)

## 3. Bukti TLS

Perintah: `curl -v https://localhost:8443/health/live` (`docs/p4a_tls.txt`):

```
* !!! WARNING !!!
* This is a debug build of libcurl, do not use in production.
* Host localhost:8443 was resolved.
* IPv6: ::1
* IPv4: 127.0.0.1
*   Trying [::1]:8443...
* schannel: SSL/TLS connection with localhost port 8443 (step 1/3)
* schannel: disabled server certificate revocation checks
* schannel: disabled automatic use of client certificate
* ALPN: curl offers http/1.1
* schannel: sending initial handshake data: sending 447 bytes.
* schannel: sent initial handshake data: sent 447 bytes
* schannel: SSL/TLS connection with localhost port 8443 (step 2/3)
* schannel: failed to receive handshake, need more data
* schannel: SSL/TLS connection with localhost port 8443 (step 2/3)
* schannel: sending next handshake data: sending 64 bytes.
* schannel: SSL/TLS handshake complete
* schannel: added 1 certificate(s) from CA file 'C:\Users\asus\AppData\Local\mkcert/rootCA.pem'
* schannel: connection hostname (localhost) did not match against certificate name (api.musiwatch.test)
* schannel: connection hostname (localhost) validated against certificate name (localhost)
* schannel: SSL/TLS connection with localhost port 8443 (step 3/3)
* ALPN: server accepted http/1.1
* Established connection to localhost (::1 port 8443) from ::1 port 13945 
  % Total    % Received % Xferd  Average Speed  Time    Time    Time   Current
                                 Dload  Upload  Total   Spent   Left   Speed
  0      0   0      0   0      0      0      0                              0* using HTTP/1.x
* sending last upload chunk of 89 bytes
* Curl_xfer_send(len=89, eos=1) -> 0, 89
> GET /health/live HTTP/1.1
> Host: localhost:8443
> User-Agent: curl/8.23.0
> Accept: */*
> 
* Request completely sent off
* schannel: remote party requests renegotiation
* schannel: renegotiating SSL/TLS connection
* schannel: SSL/TLS connection with localhost port 8443 (step 2/3)
* schannel: SSL/TLS handshake complete
* schannel: reusing certificate store from cache
* schannel: connection hostname (localhost) did not match against certificate name (api.musiwatch.test)
* schannel: connection hostname (localhost) validated against certificate name (localhost)
* schannel: SSL/TLS connection with localhost port 8443 (step 3/3)
* schannel: SSL/TLS connection renegotiated
< HTTP/1.1 200 OK
< Alt-Svc: h3=":8443"; ma=2592000
< Content-Length: 18
< Content-Type: application/json
< Date: Thu, 17 Dec 2026 22:02:40 GMT
< Server: Caddy
< Server: uvicorn
< 
{ [18 bytes data]
100     18 100     18   0      0    133      0                              0100     18 100     18   0      0    133      0                              0100     18 100     18   0      0    133      0                              0
* Connection #0 to host localhost:8443 left intact
{"status":"alive"}metrics lewat Caddy: 404
curl: (7) Failed to connect to localhost:8000 after 1 ms: Could not connect to server
```

Yang ditunjukkan keluaran di atas:

- Handshake TLS selesai (`schannel: SSL/TLS handshake complete`), memakai sertifikat yang ditandatangani CA lokal mkcert (`added 1 certificate(s) from CA file ... rootCA.pem`).
- Nama host `localhost` divalidasi terhadap nama pada sertifikat. Baris `did not match ... api.musiwatch.test` hanya pemeriksaan terhadap salah satu nama pada sertifikat sebelum `localhost` cocok.
- Respons `HTTP/1.1 200 OK` dengan `Server: Caddy`, jadi TLS diakhiri di Caddy dan permintaan diteruskan ke API (`uvicorn`).
- Di Windows, curl menonaktifkan pemeriksaan pencabutan sertifikat (`disabled server certificate revocation checks`). Itu bawaan untuk sertifikat lokal dan bukan bagian dari kontrol yang dibuat di praktik ini.
- Dua baris terakhir pada berkas yang sama memperlihatkan `/metrics` lewat Caddy dijawab 404 dan koneksi ke port 8000 gagal.

**Bukti `http://localhost:8000` gagal** (`docs/p4a_http_gagal.txt`). Sejak P4a, API tidak lagi dibuka ke host (`expose: ["8000"]` pada Compose), hanya Caddy yang membuka port 8443:

```
* !!! WARNING !!!
* This is a debug build of libcurl, do not use in production.
* Host localhost:8000 was resolved.
* IPv6: ::1
* IPv4: 127.0.0.1
*   Trying [::1]:8000...
* connect to ::1 port 8000 from :: port 45338 failed: Connection refused
*   Trying 127.0.0.1:8000...
* connect to 127.0.0.1 port 8000 from 0.0.0.0 port 45339 failed: Connection refused
* Failed to connect to localhost:8000 after 1 ms: Could not connect to server
* closing connection #0
```

Koneksi ditolak (`Connection refused`) baik lewat IPv6 maupun IPv4, sehingga API tidak dapat diakses tanpa TLS dari host.

## 4. Bukti secret

**`git log --all -- deploy/secrets`** (`docs/p4a_secret.txt`):

```
(keluaran kosong)
```

Keluaran kosong: tidak ada commit pada riwayat mana pun yang pernah menyentuh `deploy/secrets`, sehingga kunci JWT tidak pernah masuk ke repositori.

**Folder diabaikan Git:**

```
$ git check-ignore -v deploy/secrets/jwt_private.pem
.gitignore:5:deploy/secrets/    deploy/secrets/jwt_private.pem
```

**Cara kunci dimuat ke kontainer.** `scripts/gen_keys.sh` membuat pasangan kunci RSA 2048 bit di `deploy/secrets/` (folder yang diabaikan Git). Pada `docker-compose.yml`, folder itu dipasang ke kontainer API sebagai volume baca-saja, dan lokasi kuncinya diberikan lewat variabel lingkungan:

```
volumes: ["./secrets:/run/secrets/jwt:ro"]
JWT_PRIVATE_KEY_FILE: /run/secrets/jwt/jwt_private.pem
JWT_PUBLIC_KEY_FILE: /run/secrets/jwt/jwt_public.pem
```

Aplikasi membaca kedua berkas itu saat start. Kunci tidak ditanam di image dan tidak ada di kode. Catatan: skrip memakai `chmod 644` pada kunci karena kontainer berjalan sebagai `appuser` dengan UID yang berbeda; pengaturan itu hanya untuk lab, dan di produksi kunci diberikan lewat secret manager.

## 5. Pemetaan MASVS dan risiko tersisa

| Area MASVS | Kontrol yang diterapkan | Bukti |
|---|---|---|
| STORAGE | Token disimpan terenkripsi dengan kunci di Android Keystore (`auth/TokenStore.kt`), tanpa `EncryptedSharedPreferences` yang sudah deprecated; `android:allowBackup="false"` pada manifest agar data aplikasi tidak ikut tercadangkan | `AndroidManifest.xml` baris 8; `docs/p4a_tokenstore.txt` (di bawah) |
| NETWORK | Lalu lintas cleartext dilarang (`cleartextTrafficPermitted="false"` pada `network_security_config.xml`); API hanya dapat diakses lewat TLS di Caddy | bagian 3; isi `network_security_config.xml` di bawah |
| AUTH | Token JWT RS256 dengan `exp`, `iss`, `aud`; masa berlaku 15 menit; kata sandi disimpan sebagai hash bcrypt; pesan galat sama untuk nama pengguna dan kata sandi salah; `AuthInterceptor` memasang header `Authorization` dan mengarahkan pengguna login ulang saat 401 tanpa menghapus data outbox | bagian 2 (uji token) |

Isi `docs/p4a_tokenstore.txt`:

```
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <string name="access_token">8LlirQfA7dpZB3a6RkKYjmnZcgjZXUrEJNmwCjHwy/hooLsESmxWg7EgEzpgSR+T4iVr/ueDt+MzbZbUHeTaNicqVM2U61ewvRgzVQQUSJzPkxf5p0KkCk0atKVnq4ZEjQ6xfHq+ZWa1oiYEeKZh+5nwROjN37gxvXjh+GgI7lzT96aG5JASqXNk/ofGk7ssjBYdRGGvIE8XyAe1LgMKM2Ub5ZCCHnsVkCAh9+1RKwCxYzCNH140yXOwAYSQFPpqdLQjuIDhVyoBFRxvgdCkDhT7q0tCBlVvOf5uSLx6OGYQJq1lKRRzxhYOBtQFPMF4GOq0XYoI24IjM541D8R565TXU4PWFGYe01PRsmvt7JHy8fZiV0QbtdFUyISsQPxgwXc0oAM3G0TW52nfYjfDfr+conlZJ1NnUhoz/8+O0rgN/AfoAsmkGuLF47G3JxetzXI52XOgMLh4Koi2rnqsdN4vhw0a8V3c3zudi+cmjbxGz+criQh6KG/zxesLTDKP56Ffj9HxLBCoB7KsCiNp82AQa7P8SRTHhuDImsw7jtoT1MfElyD/ty7kt9tG4flc/WiFk4KfdzGiiTMqZ0tbuY8DE/mRQHNeJ2wjiso7IsLWkKoAENZ6Sp4/xut5lvOnqOlZ19iQs8CE5Ma4zD9k0RLtNC2jmpnrSK1j3DviqR5Q1TJm6VVenej2D/yrch3aTgjZ8HtXkpnNKTxya+qaRIA08VL1oY9l1YBs//fBZPOBBgfRas16LbfoqJFBX0gs1l2MWQbO4RhnusWRQIb5GfZ9chf5jqawa5Es8wS6KG/ynDaYGiBXkVXTnlr8it9qBJgn2KBW/43F5Ga14j+p4UC6aVgVIWpkEPDzKPypoNkEOOvegh+fylMa6Q==</string>
</map>
```

(TODO: jelaskan singkat apa yang ditunjukkan keluaran di atas.)

Isi `android/app/src/main/res/xml/network_security_config.xml`:

```
<?xml version="1.0" encoding="utf-8"?>
<network-security-config>
  <base-config cleartextTrafficPermitted="false">
    <trust-anchors>
      <certificates src="system" />
      <certificates src="user" />
    </trust-anchors>
  </base-config>
</network-security-config>
```

**Risiko yang masih tersisa.** Konfigurasi di atas mempercayai sertifikat CA yang dipasang pengguna (`src="user"`) pada `base-config`, yang berlaku untuk semua build, bukan hanya build debug. Itu diperlukan agar emulator menerima sertifikat mkcert, tetapi pada aplikasi yang dirilis, penyerang yang berhasil memasang CA di perangkat dapat menyadap lalu lintas TLS (man-in-the-middle). Perbaikan yang disarankan modul: biarkan `base-config` hanya melarang cleartext, dan pindahkan kepercayaan terhadap CA pengguna ke blok `<debug-overrides>` sehingga hanya berlaku di build debug.

Risiko lain yang disadari: login memakai pola username dan password langsung dari aplikasi (setara ROPC, yang tidak dianjurkan RFC 9700 untuk produksi; diterima di lab karena API dan aplikasi milik sendiri), tidak ada refresh token, tidak ada pembatasan laju pada login, dan kunci JWT berizin 644 hanya untuk lab.

## 6. (Opsional) Refresh token yang dirotasi dan dapat dicabut

Tidak dikerjakan pada praktik ini (bagian opsional).

## Sumber dan bantuan (termasuk AI generatif)

- Modul Praktikum FSK4110 Komputasi Bergerak dan Awan, Revisi 2 (Praktik 4a).
- Paket kode dosen `musiwatch-praktikum-fsk4110-revisi2.zip`, folder `p4a-security` (TODO: sebutkan berkas yang benar-benar dipakai, misalnya `auth.py`, `stations.py`, `measurements.py`, `conftest.py`, `test_security.py`, `Caddyfile`, `gen_keys.sh`, `gen_certs.sh`, `TokenStore.kt`, `AuthInterceptor.kt`).
- Bantuan AI generatif: Claude (Anthropic) dipakai untuk memandu langkah praktik dan menyusun draf teks lembar kerja ini. Draf kemudian diperiksa dan disesuaikan oleh penulis. Semua keluaran terminal dihasilkan sendiri di laptop penulis.

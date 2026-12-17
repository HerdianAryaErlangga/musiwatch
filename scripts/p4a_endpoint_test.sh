#!/usr/bin/env bash
set -uo pipefail
CA="$(mkcert -CAROOT)/rootCA.pem"; B=https://localhost:8443
IB=$(bash scripts/login.sh petugas.ib musiwatch-lab-1)
SU=$(bash scripts/login.sh petugas.su musiwatch-lab-2)
code() { curl -s -o /dev/null -w '%{http_code}' --cacert "$CA" "$@"; }
j() { curl -s --cacert "$CA" -H 'content-type: application/json' "$@"; }
ID=$(python -c 'import uuid;print(uuid.uuid4())')
push() { # $1=token $2=station $3=officer_id
  j -X POST "$B/v1/sync/push" -H "Authorization: Bearer $1" \
    -d "{\"changes\":[{\"id\":\"$ID\",\"station_id\":\"$2\",\"officer_id\":\"$3\",\"ph\":7.1,\"measured_at\":\"2026-11-10T08:00:00Z\"}]}"; echo; }

echo "S  tanpa token            (401): $(code $B/v1/stations/S-001/measurements)"
echo "S  token acak             (401): $(code -H 'Authorization: Bearer abc.def.ghi' $B/v1/stations/S-001/measurements)"
echo "I  IB ke S-001 sendiri    (200): $(code -H "Authorization: Bearer $IB" $B/v1/stations/S-001/measurements)"
echo "I  IB ke S-002 (BOLA)     (403): $(code -H "Authorization: Bearer $IB" $B/v1/stations/S-002/measurements)"
echo "I  SU ke S-002 sendiri    (200): $(code -H "Authorization: Bearer $SU" $B/v1/stations/S-002/measurements)"
echo "E  push IB ke S-002 -> harus status forbidden:"; push "$IB" S-002 u-ib-1
echo "T  push IB ke S-001 dengan officer_id palsu 'u-admin-palsu' -> harus created:"; push "$IB" S-001 u-admin-palsu
echo "I  pull IB: jumlah baris per stasiun (hanya wilayah ilir-barat, nomor ganjil):"
curl -s --cacert "$CA" -H "Authorization: Bearer $IB" "$B/v1/sync/pull?since=0&limit=500" | grep -o '"station_id":"S-[0-9]*"' | sort | uniq -c | head
echo "I  pull SU (tidak boleh ada S-001):"
curl -s --cacert "$CA" -H "Authorization: Bearer $SU" "$B/v1/sync/pull?since=0&limit=500" | grep -o '"station_id":"S-[0-9]*"' | sort | uniq -c | head
echo "D  batch 501 item         (422): $(python -c "
import json,uuid
print(json.dumps({'changes':[{'id':str(uuid.uuid4()),'station_id':'S-001','measured_at':'2026-11-10T08:00:00Z'} for _ in range(501)]}))" \
  | curl -s -o /dev/null -w '%{http_code}' --cacert "$CA" -H "Authorization: Bearer $IB" -H 'content-type: application/json' -X POST "$B/v1/sync/push" -d @-)"

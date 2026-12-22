"""Ambil SBOM image dari GHCR tanpa Docker (hanya Python 3, pustaka standar).
Pakai:  python sbom_ghcr.py [tag]
Package privat: set GHCR_USER dan GHCR_TOKEN (token klasik, izin read:packages)."""
import base64, json, os, sys, urllib.request, urllib.error

REPO = "herdianaryaerlangga/musiwatch-api"
TAG = sys.argv[1] if len(sys.argv) > 1 else "a4063b9f7a6ddfe43157d6d71446a9347d011acc"
HOST = "https://ghcr.io"

class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *a, **k):
        return None
opener = urllib.request.build_opener(NoRedirect)

def get(url, headers=None):
    req = urllib.request.Request(url, headers=headers or {})
    try:
        return opener.open(req).read()
    except urllib.error.HTTPError as e:
        if e.code in (301, 302, 303, 307, 308):      # blob: ikuti redirect tanpa header Authorization
            return urllib.request.urlopen(e.headers["Location"]).read()
        raise

hdr = {}
user, pw = os.environ.get("GHCR_USER"), os.environ.get("GHCR_TOKEN")
if user and pw:
    hdr["Authorization"] = "Basic " + base64.b64encode(f"{user}:{pw}".encode()).decode()
tok = json.loads(get(f"{HOST}/token?service=ghcr.io&scope=repository:{REPO}:pull", hdr))["token"]
auth = {"Authorization": "Bearer " + tok}
ACC = ", ".join(["application/vnd.oci.image.index.v1+json",
                 "application/vnd.oci.image.manifest.v1+json",
                 "application/vnd.docker.distribution.manifest.list.v2+json"])

def manifest(ref):
    return json.loads(get(f"{HOST}/v2/{REPO}/manifests/{ref}", {**auth, "Accept": ACC}))

index = manifest(TAG)
found = False
for m in index.get("manifests", []):
    if m.get("annotations", {}).get("vnd.docker.reference.type") != "attestation-manifest":
        continue
    for layer in manifest(m["digest"]).get("layers", []):
        pred = layer.get("annotations", {}).get("in-toto.io/predicate-type", "")
        if "spdx" not in pred.lower():
            continue
        stmt = json.loads(get(f"{HOST}/v2/{REPO}/blobs/{layer['digest']}", auth))
        pk = stmt["predicate"]["packages"]
        print(len(pk), "paket (SPDX), attestation", m["digest"][:19])
        for x in pk:
            if x["name"].lower() in ("pyjwt", "fastapi", "uvicorn"):
                print(" ", x["name"], x.get("versionInfo"))
        found = True
if not found:
    print("SBOM tidak ditemukan pada tag", TAG)

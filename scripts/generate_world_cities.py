#!/usr/bin/env python3
"""Generate the offline catalogue from a local GeoNames dump (see docs/development/WORLD-CITIES.md)."""
import argparse
import gzip
import hashlib
import io
import json
from pathlib import Path
import zipfile

ROOT = Path(__file__).resolve().parents[1]
p = argparse.ArgumentParser()
p.add_argument('source', type=Path, help='Directory containing cities15000.zip, countryInfo.txt, admin1CodesASCII.txt')
a = p.parse_args()
countries = {}
for line in (a.source / 'countryInfo.txt').read_text().splitlines():
    if line and not line.startswith('#'):
        f = line.split('\t'); countries[f[0]] = f[4]
admins = dict((f[0], f[1]) for f in (line.split('\t') for line in (a.source / 'admin1CodesASCII.txt').read_text().splitlines()))
rows = []
with zipfile.ZipFile(a.source / 'cities15000.zip') as z:
    for line in z.read('cities15000.txt').decode().splitlines():
        f = line.split('\t')
        if not f[17]: raise ValueError(f'Missing timezone: {f[0]}')
        region = ', '.join(dict.fromkeys(filter(None, [admins.get(f'{f[8]}.{f[10]}'), countries[f[8]]])))
        aliases = list(dict.fromkeys([f[2]] + f[3].split(',')))
        rows.append([f[0], f[1], region, f[8], f[17], f[4], f[5], f[14], '|'.join(aliases)])
rows.sort(key=lambda r: (-int(r[7]), r[0]))
asset = ROOT / 'app/src/main/assets/world-cities.tsv.gzip'
asset.parent.mkdir(parents=True, exist_ok=True)
raw = '\n'.join('\t'.join(r) for r in rows) + '\n'
asset.write_bytes(gzip.compress(raw.encode(), mtime=0))
metadata = {
    'source': 'https://download.geonames.org/export/dump/cities15000.zip',
    'scope': 'GeoNames cities15000: cities with population >15000 and capitals',
    'cities': len(rows),
    'countries': {c: sum(r[3] == c for r in rows) for c in sorted({r[3] for r in rows})},
    'sha256': {n: hashlib.sha256((a.source / n).read_bytes()).hexdigest() for n in ['cities15000.zip', 'countryInfo.txt', 'admin1CodesASCII.txt']},
}
(ROOT / 'app/src/main/assets/world-cities-manifest.json').write_text(json.dumps(metadata, indent=2) + '\n')
print(f'{len(rows)} cities, {len(metadata["countries"])} countries/territories, {asset.stat().st_size} compressed bytes')

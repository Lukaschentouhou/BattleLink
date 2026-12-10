"""Fetch pinned optional Xaero test mods from their publisher's Modrinth entries."""
from pathlib import Path
import urllib.request,json,hashlib
TARGETS=[('xaeros-minimap','fabric-1.21.11-26.6.2','xaero.jar'),('xaeros-world-map','fabric-1.21.11-1.47.2','xaeros-world-map.jar')]
root=Path(__file__).resolve().parents[1]/'.tools'
root.mkdir(exist_ok=True)
for project,version,filename in TARGETS:
    versions=json.load(urllib.request.urlopen(f'https://api.modrinth.com/v2/project/{project}/version'))
    release=next(v for v in versions if v['version_number']==version)
    asset=next(f for f in release['files'] if f['primary'])
    data=urllib.request.urlopen(asset['url']).read()
    assert hashlib.sha512(data).hexdigest()==asset['hashes']['sha512']
    (root/filename).write_bytes(data)
    print(filename, version, 'verified')

# Loom local-file development dependencies need the publisher's nested library explicitly.
import zipfile
with zipfile.ZipFile(root/'xaero.jar') as z:
    for name in z.namelist():
        if name.startswith('META-INF/jars/') and name.endswith('.jar'):
            (root/Path(name).name).write_bytes(z.read(name))

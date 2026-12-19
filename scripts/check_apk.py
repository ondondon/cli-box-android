"""Release guard. Reject bundled runtimes, payloads, or signing material."""
import re
import sys
import zipfile
from pathlib import Path

path = Path(sys.argv[1])
allowed = re.compile(r'(AndroidManifest\.xml|classes\.dex|resources\.arsc|res/[\w/.-]+\.xml|'
                     r'META-INF/(com/android/build/gradle/app-metadata\.properties|'
                     r'version-control-info\.textproto|MANIFEST\.MF|[\w-]+\.(?:SF|RSA|EC|DSA)))')
if path.stat().st_size > 1024*1024:
    raise SystemExit('Unexpected APK size')
with zipfile.ZipFile(path) as z:
    if len(set(z.namelist())) != len(z.namelist()) or 'classes.dex' not in z.namelist():
        raise SystemExit('Invalid APK layout')
    for entry in z.infolist():
        if not allowed.fullmatch(entry.filename) or entry.file_size > 1024*1024:
            raise SystemExit('Unexpected APK entry ' + entry.filename)
        data = z.read(entry)
        if b'\x7fELF' in data or b'PRIVATE KEY-----' in data:
            raise SystemExit('Unexpected native binary or key')
print('APK check passed. No assets, native executables, or CLI packages.')

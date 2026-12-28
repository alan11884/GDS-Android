"""Compare two existing APKs without installing them. Only the previous APK is needed for inventory."""
import argparse
import hashlib
import os
from pathlib import Path
import re
import subprocess


def inspect_apk(tools, path):
    aapt = tools / ('aapt.exe' if os.name == 'nt' else 'aapt')
    java = Path(os.environ['JAVA_HOME']) / 'bin/java'
    manifest = subprocess.check_output([aapt, 'dump', 'badging', path], encoding='utf8')
    package = re.search(r"^package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'", manifest)
    if not package or package[1] != 'com.gds.movil':
        raise SystemExit('Paquete incompatible')
    info = subprocess.check_output([java, '-jar', tools / 'lib/apksigner.jar', 'verify', '--print-certs', path],
                                   encoding='utf8')
    signatures = re.findall(r'Signer #\d+ certificate SHA-256 digest: ([a-fA-F0-9]{64})', info)
    if len(signatures) != 1:
        raise SystemExit('Se requiere revisar los firmantes')
    debug = 'CN=Android Debug' in info or "application-debuggable" in manifest
    print(path.name, package[3], package[2], signatures[0], 'DEPURACIÓN' if debug else '')
    return int(package[2]), package[3], signatures[0], debug


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('build_tools', type=Path)
    parser.add_argument('previous', type=Path)
    parser.add_argument('candidate', type=Path, nargs='?')
    args = parser.parse_args()
    previous = inspect_apk(args.build_tools, args.previous)
    if args.candidate is None:
        raise SystemExit('Solo inventario. Falta verificar el APK candidato.')
    candidate = inspect_apk(args.build_tools, args.candidate)
    if candidate[:2] != (15, '0.13.0') or previous[0] >= candidate[0]:
        raise SystemExit('Versión incompatible con APP-05')
    if candidate[2] != previous[2]:
        raise SystemExit('Firma distinta. Bloquear la actualización directa.')
    if candidate[3]:
        raise SystemExit('Compilación o firma de depuración. No publicar en producción.')
    size = args.candidate.stat().st_size
    if not 0 < size <= 100 * 1024**2:
        raise SystemExit('Tamaño fuera del límite de Django')
    print('Verificación local correcta', size, 'bytes', hashlib.sha256(args.candidate.read_bytes()).hexdigest())

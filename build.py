"""Compile the mod locally; only a JDK and Python are needed. Does not start iMindMap."""
from pathlib import Path
import argparse
import subprocess
import zipfile
import os
import struct

parser = argparse.ArgumentParser()
parser.add_argument('--jdk', type=Path, default=Path(r'C:\Program Files\Java\jdk-23'))
parser.add_argument('--work', type=Path, required=True, help='Writable folder for intermediate class files')
parser.add_argument('--java8', type=Path, default=Path(r'C:\Program Files (x86)\ThinkBuzan\iMindMap 10\jre'))
args = parser.parse_args()
base = Path(__file__).resolve().parent
classes = args.work.resolve() / 'classes'
classes.mkdir(parents=True, exist_ok=True)
subprocess.run([str(args.jdk / 'bin' / 'javac.exe'), '-source', '8', '-target', '8', '-Xlint:-options',
                '-bootclasspath', str(args.java8/'lib/rt.jar'),
                '-encoding', 'UTF-8', '-d', str(classes), *map(str, (base / 'src/mod').glob('*.java'))], check=True)
target = base / 'imindmap-mod.jar'
with zipfile.ZipFile(target, 'w', zipfile.ZIP_DEFLATED) as jar:
    jar.writestr('META-INF/MANIFEST.MF', (base / 'manifest.mf').read_text().replace('\n', '\r\n'))
    for cls in sorted((classes / 'mod').glob('*.class')):
        # The source build folder must be dedicated to production classes.
        if cls.name.startswith(('ExportTest', 'AgentBootTest', 'CardRegressionTest', 'DpiProbe', 'LicenseGuardTest', 'InstanceServerTest', 'PrintRedirectTest')):
            continue
        jar.write(cls, cls.relative_to(classes).as_posix())
print(target)


def exe_icon(exe, ico):
    """Copies the first icon group of a Windows executable into an .ico file (all sizes)."""
    data = exe.read_bytes()
    pe = struct.unpack_from('<I', data, 0x3C)[0]
    sections, optional_size = struct.unpack_from('<H', data, pe + 6)[0], struct.unpack_from('<H', data, pe + 20)[0]
    optional = pe + 24
    directories = optional + (96 if struct.unpack_from('<H', data, optional)[0] == 0x10B else 112)
    root_rva = struct.unpack_from('<I', data, directories + 2 * 8)[0]
    table = optional + optional_size
    spans = [struct.unpack_from('<IIII', data, table + 40 * i + 8) for i in range(sections)]

    def offset(rva):
        for size, address, raw_size, raw in spans:
            if address <= rva < address + max(size, raw_size):
                return rva - address + raw
        raise ValueError('RVA fuori dalle sezioni')

    root = offset(root_rva)

    def entries(directory):
        named, ids = struct.unpack_from('<HH', data, directory + 12)
        for i in range(named + ids):
            name, target = struct.unpack_from('<II', data, directory + 16 + 8 * i)
            yield name, target

    def first_data(target):
        while target & 0x80000000:  # descend name and language levels, taking the first entry
            target = next(entries(root + (target & 0x7FFFFFFF)))[1]
        rva, size = struct.unpack_from('<II', data, root + target)
        return data[offset(rva):offset(rva) + size]

    types = dict(entries(root))
    group = first_data(types[14])  # RT_GROUP_ICON
    icons = {name: target for name, target in entries(root + (types[3] & 0x7FFFFFFF))}  # RT_ICON
    count = struct.unpack_from('<H', group, 4)[0]
    images = []
    for i in range(count):
        w, h, colors, reserved, planes, bits, size, ident = struct.unpack_from('<BBBBHHIH', group, 6 + 14 * i)
        images.append(((w, h, colors, reserved, planes, bits), first_data(icons[ident])))
    out = bytearray(struct.pack('<HHH', 0, 1, count))
    position = 6 + 16 * count
    for header, image in images:
        out += struct.pack('<BBBBHHII', *header, len(image), position)
        position += len(image)
    for _, image in images:
        out += image
    ico.write_bytes(bytes(out))


csc = Path(os.environ.get('WINDIR', r'C:\Windows')) / 'Microsoft.NET/Framework64/v4.0.30319/csc.exe'
launcher = [str(csc), '/nologo', '/target:winexe',
            '/reference:System.Management.dll', '/reference:System.Windows.Forms.dll']
# The launcher shows iMindMap's own icon, read from the local installation (it is not stored in the repository).
icon = args.work.resolve() / 'imindmap.ico'
try:
    exe_icon(args.java8.parent / 'iMindMap 10.exe', icon)
    launcher.append('/win32icon:' + str(icon))
except Exception as error:
    print('Icona di iMindMap non trovata, launcher senza icona:', error)
subprocess.run(launcher + ['/out:' + str(base / 'Avvia iMindMap Mod.exe'), str(base / 'src/Launcher.cs')], check=True)

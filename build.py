"""Compile the mod locally; only a JDK and Python are needed. Does not start iMindMap."""
from pathlib import Path
import argparse
import subprocess
import zipfile
import os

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
csc = Path(os.environ.get('WINDIR', r'C:\Windows')) / 'Microsoft.NET/Framework64/v4.0.30319/csc.exe'
subprocess.run([str(csc), '/nologo', '/target:winexe',
                '/reference:System.Management.dll', '/reference:System.Windows.Forms.dll',
                '/out:' + str(base / 'Avvia iMindMap Mod.exe'), str(base / 'src/Launcher.cs')], check=True)

"""Build with Python 3.10+ and JDK 25. Run dependencies.py first."""
from pathlib import Path
from subprocess import run
import os, shutil, sys, zipfile, tempfile
root=Path(__file__).resolve().parent
os.chdir(root)
build=root/'build'
build.mkdir(exist_ok=True)
jdk=Path(os.environ.get('JAVA_HOME',root.parent/'jdk'))/'bin'
def tool(name):
    path=jdk/(name+('.exe' if os.name=='nt' else ''))
    return str(path) if path.exists() else name
def pack(name,main,files):
    with zipfile.ZipFile(build/name,'w',zipfile.ZIP_DEFLATED,compresslevel=8) as jar:
        jar.writestr('META-INF/MANIFEST.MF','Manifest-Version: 1.0\r\n'+('Main-Class: '+main+'\r\n' if main else '')+'\r\n')
        for p,base in files:jar.write(p,p.relative_to(base).as_posix())
cp=os.pathsep.join(('../deps/*','../deps/lib/*','../deps/api/*'))
args=[tool('javac'),'-proc:none','--release','25','-encoding','UTF-8','-cp']
out=Path(tempfile.mkdtemp(dir=build))
try:
    run(args+[cp,'-d',str(out),*map(str,sorted(Path('src/main/java').rglob('*.java')))],check=True)
    cls=[(p,out) for p in sorted(out.rglob('*.class'))]
    res=Path('src/main/resources')
    mod=[f for f in cls ]+[(p,res) for p in sorted(res.rglob('*')) if p.is_file()]
    pack('Pocket-1.6.3.jar','',mod)
    pack('relay.jar','dev.pocket.Relay',[f for f in cls if f[0].name.startswith(('Wire','Relay'))])
    print('Built Pocket-1.6.3.jar and relay.jar',flush=True)
    if '--test' in sys.argv:
        run(args+[os.pathsep.join([str(out),cp]),'-d',str(out),*map(str,sorted(Path('src/test/java').rglob('*.java')))],check=True)
        for name in ['GameTest','PhoneTest','SettingsUITest','PhotoAlbumsTest','ExtraAppsTest','GoogleTest','GoogleSessionTest','YouTubeTest','MapsTest','SnapTest','NotesUITest','WeatherUITest','MusicUITest','AssistantUITest','AssistantModelTest','AssistantBundleTest','AssistantSearchTest','AssistantWorldTest','AssistantOfflineTest','RenderPerfTest','WebViewInteractionTest','CameraTest','SelfieTest','FaceTimeCameraTest','VideoRecorderTest','VideoPlayerTest','FrameReaderTest','NumberTest','StreamTest','HostTest','RelayCheck']:
            if (out/('dev/pocket/'+name+'.class')).exists():
                extra=[str(Path(os.environ["POCKET_TEST_CERT"]).resolve())] if name=="RelayCheck" and os.environ.get("POCKET_TEST_CERT") else []
                run([tool('java'),'-Djava.awt.headless=true','-cp',os.pathsep.join([str(out),str(res),'../deps/lib/*','../deps/client.jar']),'dev.pocket.'+name,*extra],check=True,timeout=100)
finally:
    shutil.rmtree(out,ignore_errors=True)

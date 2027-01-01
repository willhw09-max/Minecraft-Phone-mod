"""Run python port120/deps.py once, then python port120/build.py --probe."""
import argparse, sys, json, os, shutil, subprocess, tempfile, zipfile
from pathlib import Path
from compat import adapt
from deps import root, d, tool, remap

port=root/'port120'
jre=str(d/'runtime17/bin/java.exe') if (d/'runtime17/bin/java.exe').exists() else tool('java')
build=root/'build'
build.mkdir(exist_ok=True)
output=build/'Pocket-1.11.4-allowance.2-mc1.20.1.jar'
def cp(*entries):return os.pathsep.join(map(str,entries))
def javac(dest,libs,sources):
    sources=list(map(Path,sources))
    args=dest.parent/'sources.txt'
    args.write_text(''.join('"'+s.as_posix()+'"\n' for s in sources),encoding='utf8')
    subprocess.run([tool('javac'),'--release','17','-Xmaxerrs','250','-encoding','UTF-8','-proc:none','-d',dest,'-cp',libs,'@'+str(args)],check=True)

def assemble(tmp):
    src=tmp/'src'
    shutil.copytree(root/'src/main/java',src)
    shutil.copytree(port/'dev',src/'dev',dirs_exist_ok=True)
    world=src/'dev/pocket/AssistantWorld.java'
    world.write_text(world.read_text('utf8').replace('level.getDefaultClockTime()', 'level.getDayTime()'),'utf8')
    world.write_text(world.read_text('utf8').replace("Identifier","ResourceLocation").replace(".identifier()", ".location()").replace("getNonEquipmentItems()", "items"),'utf8')
    for name,replacements in {
        "PhotoNearby":{"getGameProfile().name()":"getGameProfile().getName()"},
        "MapsWorld":{".chunk.status.ChunkStatus":".chunk.ChunkStatus",".identifier()":".location()","getMinY()":"getMinBuildHeight()"},
        "Phone":{"Minecraft 1.21.11":"Minecraft 1.20.1"},
        "CommunityApps":{".setStrictness(Strictness.STRICT)":""},
    }.items():
        p=src/'dev/pocket'/(name+'.java')
        data=p.read_text('utf8')
        for a,b in replacements.items():data=data.replace(a,b)
        p.write_text(data,'utf8')
    guide=src/'dev/pocket/AssistantRecipes.java'
    guide.write_text(guide.read_text('utf8').replace('26.3','1.20.1'),'utf8')
    held=src/'dev/pocket/HeldArm.java'
    held.write_text(held.read_text('utf8').replace('mc.getDeltaTracker().getGameTimeDeltaPartialTick(false)','mc.getFrameTime()'),'utf8')
    adapt(src)
    classes=tmp/'classes'
    libs=[d/'client.jar',d/'loader.jar',d/'mixin.jar',*sorted(d.glob('named-fabric-*.jar'))]
    javac(classes,cp(*libs,d/'lib/*'),sorted(src.rglob('*.java')))
    shutil.copytree(root/'src/main/resources',classes,dirs_exist_ok=True)
    recipes=classes/'assets/pocket/assistant'
    (recipes/'vanilla-recipes-26.3.tsv').unlink()
    subprocess.run([sys.executable,port/'recipes.py',d/'vanilla.jar',recipes/'vanilla-recipes-1.20.1.tsv','1.20.1'],check=True)
    for name in ['fabric.mod.json','pocket.mixins.json']:
        path=classes/name
        data=json.loads(path.read_text('utf8'))
        if name=='fabric.mod.json':
            data.update(version='1.11.4-allowance.2',depends={'minecraft':'1.20.1','fabricloader':'>=0.20.1','fabric-api':'>=0.92.2','java':'>=17'})
        else:data['compatibilityLevel']='JAVA_17'
        path.write_text(json.dumps(data,indent=2)+'\n','utf8')
    with zipfile.ZipFile(tmp/'named.jar','w',zipfile.ZIP_DEFLATED) as z:
        z.writestr('META-INF/MANIFEST.MF','Manifest-Version: 1.0\r\n\r\n')
        for f in sorted(classes.rglob('*')):
            if f.is_file():z.write(f,f.relative_to(classes).as_posix())
    remap(tmp/'named.jar',tmp/'production.jar','named','intermediary',libs,mixins=True)

def tests(tmp):
    import sys
    sys.path.insert(0,str(root))
    from checks import SUITES
    libs=[tmp/'named.jar',d/'client.jar',d/'loader.jar',d/'mixin.jar',*sorted(d.glob('named-fabric-*.jar'))]
    compiled=tmp/'test'
    tests=tmp/'testsrc'
    shutil.copytree(root/'src/test/java',tests)
    adapt(tests)
    javac(compiled,cp(*libs,d/'lib/*'),sorted(tests.rglob('*.java')))
    with zipfile.ZipFile(tmp/'checks-named.jar','w',zipfile.ZIP_DEFLATED) as z:
        for f in sorted(compiled.rglob('*.class')):z.write(f,f.relative_to(compiled).as_posix())
    remap(tmp/'checks-named.jar',tmp/'checks.jar','named','intermediary',libs)
    runtime=cp(tmp/'checks.jar',tmp/'production.jar',d/'runtime.jar',d/'lib/*',d/'loader.jar',d/'api.jar')
    failures=[]
    for name in SUITES:
        props=['-Djava.awt.headless=true']
        extra=[str(Path(os.environ['POCKET_TEST_CERT']).resolve())] if name in ('RelayCheck','RelaySetupTest') and os.environ.get('POCKET_TEST_CERT') else []
        if name=='RelaySetupTest' and extra:
            hosts=tmp/'loopback.hosts'
            hosts.write_text('127.0.0.1 relay.pocket.test localhost\n',encoding='ascii')
            props.append('-Djdk.net.hosts.file='+str(hosts.resolve()))
        result=subprocess.run([jre,*props,'-cp',runtime,'dev.pocket.'+name,*extra],cwd=root,timeout=110)
        if result.returncode:failures.append(name)
    if failures:raise RuntimeError('Failed tests '+', '.join(failures))
    print(len(SUITES),'production tests passed',flush=True)

def probe(tmp,jar):
    names={}
    with (d/'merged.tiny').open(encoding='utf8') as mapping:
        for line in mapping:
            if line.startswith('c\t'):
                _,_,runtime,named=line.rstrip('\n').split('\t')
                names[named]=runtime.replace('/','.')
    handlers={'renderer/entity/layers/ItemInHandLayer':'showHandset','model/HumanoidModel':'selfieArm','Camera':'selfieDistance,selfieHandYaw,actualSelfieDistance',
              'Options':'borrowCamera','renderer/ItemInHandRenderer':'heldBareArm',
              'gui/Gui':'Gui,focused','renderer/GameRenderer':'Camera,fov,begin,arm,restore,clearAbandoned,skipBorrowedScreenshot'}
    args=[names['net/minecraft/client/'+k]+'='+v for k,v in handlers.items()]
    args.append(names['com/mojang/blaze3d/platform/NativeImage']+'=pixels')
    out=tmp/'probe'
    javac(out,cp(d/'loader.jar'),[port/'PortProbe.java'])
    natives=[d/'native/*'] if os.environ.get('POCKET_PROBE_CONTROLS')=='1' else []
    libs=cp(out,d/'mixin.jar',d/'asm/*',d/'loader.jar',d/'intermediary.jar',d/'lib/*',d/'vanilla.jar',*natives)
    game=tmp/'game'
    for name in ('tmp','home','assets'):(game/name).mkdir(parents=True)
    result=subprocess.run([jre,'-Xmx1400m','-Djava.awt.headless=true','-Dfabric.noGui=true',
        '-Dpocket.probe.controls='+('true' if natives else 'false'),
        '-Duser.home='+str(game/'home'),'-Djava.io.tmpdir='+str(game/'tmp'),'-Dfabric.addMods='+cp(d/'api.jar',jar),
        '-cp',libs,'PortProbe',*args],cwd=game,timeout=90,env={**os.environ,'ALSOFT_DRIVERS':'null'},
        stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    (build/'port120-probe.log').write_bytes(result.stdout)
    log=result.stdout.decode('utf8','replace')
    print(log,flush=True)
    if result.returncode or 'PROBE PASS' not in log:raise RuntimeError('Knot probe failed')

if __name__=='__main__':
    parser=argparse.ArgumentParser()
    parser.add_argument('--probe',action='store_true')
    parser.add_argument('--test',action='store_true')
    parser.add_argument('--verify',type=Path,help='Probe existing production jar without rebuilding')
    opt=parser.parse_args()
    with tempfile.TemporaryDirectory(dir=build) as temp:
        tmp=Path(temp)
        if opt.verify:probe(tmp,opt.verify.resolve())
        else:
            assemble(tmp)
            if opt.probe:probe(tmp,tmp/'production.jar')
            if opt.test:tests(tmp)
            (tmp/'production.jar').replace(output)
            print('Built',output,flush=True)

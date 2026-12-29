"""Local dependencies only. Original game and mappings must never be included in the distributable."""
from pathlib import Path
import hashlib, os, subprocess, json, zipfile, concurrent.futures as cf, time, urllib.request
root=Path(__file__).resolve().parent.parent
d=root.parent/'mc12111'
d.mkdir(exist_ok=True)
jdk=Path(os.environ.get('JAVA_HOME',root.parent/'jdk'))/'bin'
def tool(n):
    p=jdk/(n+('.exe' if os.name=='nt' else ''))
    return str(p) if p.is_file() else n
def read(url):
    for i in range(4):
        try:
            with urllib.request.urlopen(url,timeout=40) as r:return r.read()
        except Exception:
            if i==3:raise
            time.sleep(i+1)
def get(spec):
    name,url,sha=spec
    p=d/name;p.parent.mkdir(exist_ok=True)
    if p.is_file() and hashlib.sha1(p.read_bytes()).hexdigest()==sha:return p
    src=root.parent/'deps'/name
    if src.is_file() and hashlib.sha1(src.read_bytes()).hexdigest()==sha:buf=src.read_bytes()
    else:buf=read(url)
    if hashlib.sha1(buf).hexdigest()!=sha:raise RuntimeError('Hash mismatch '+name+' length '+str(len(buf)))
    p.write_bytes(buf)
    return p
def java(*args):subprocess.run([tool("java"),"-Djava.awt.headless=true","-Xmx2100m",*args],cwd=d,check=True)
def remap(src,out,a,b,libs=(),mixins=False):
    path=d/out
    temp=d/(path.stem+'-new.jar')
    if temp.exists():temp.unlink()
    java('-cp','tiny.jar','net.fabricmc.tinyremapper.Main',src,temp,'merged.tiny',a,b,*libs,'--threads=5','--ignoreConflicts',*(['--extension=mixin'] if mixins else []))
    temp.replace(path)
def setup():
    man=json.loads(read('https://piston-meta.mojang.com/mc/game/version_manifest_v2.json'))
    v=next(x for x in man['versions'] if x['id']=='1.21.11')
    spec=json.loads(get(('version.json',v['url'],v['sha1'])).read_bytes())
    jobs=[]
    for name,sha in {'asm-analysis': '8d49f14d51f632cb1d87c88d1ceaf50db0d8af1b', 'asm-commons': '4229e4c55fd8e01c23f9fe9884075cc628aacc50', 'asm-tree': 'e244332a17564c1d1572449399a842de35881be2', 'asm-util': '7bb9d450e8d4cbf9f9e04096c44bbfe7fba80b15', 'asm': 'ada2141c0cc52ee8f5c48cd5fa4ce0e794f22236'}.items():
        jobs.append(('asm/'+name+'.jar',f'https://repo.maven.apache.org/maven2/org/ow2/asm/{name}/9.10.1/{name}-9.10.1.jar',sha))
    for kind,name in [('client','vanilla.jar'),('client_mappings','official.txt')]:
        a=spec['downloads'][kind];jobs.append((name,a['url'],a['sha1']))
    for lib in spec['libraries']:
        a=lib.get('downloads',{}).get('artifact')
        if a and 'natives-' not in a['path']:jobs.append(('lib/'+a['path'].split('/')[-1],a['url'],a['sha1']))
    for name,path in [('tiny','tiny-remapper/0.12.3/tiny-remapper-0.12.3-fat'),('mapping','mapping-io/0.8.0/mapping-io-0.8.0'),('intermediary','intermediary/1.21.11/intermediary-1.21.11-v2'),('api','fabric-api/fabric-api/0.141.7+1.21.11/fabric-api-0.141.7+1.21.11'),('loader','fabric-loader/0.20.1/fabric-loader-0.20.1'),('mixin','sponge-mixin/0.17.5+mixin.0.8.7/sponge-mixin-0.17.5+mixin.0.8.7')]:
        url='https://maven.fabricmc.net/net/fabricmc/'+path+'.jar'
        jobs.append((name+'.jar',url,read(url+'.sha1').decode().strip().split()[0]))
    with cf.ThreadPoolExecutor(9) as pool:
        fs=[pool.submit(get,j) for j in jobs]
        for f,j in zip(fs,jobs):
            if f.exception(): print(j[0],f.exception(),flush=True)
        for f in fs:f.result()
    print('Verified',len(jobs),'dependencies',flush=True)
    with zipfile.ZipFile(d/'intermediary.jar') as z:(d/'intermediary.tiny').write_bytes(z.read('mappings/mappings.tiny'))
    with zipfile.ZipFile(d/'api.jar') as z:
        for item in z.namelist():
            if item.endswith('.jar') and any(n in item for n in ['fabric-key-binding-api','fabric-lifecycle-events','fabric-api-base']):
                (d/Path(item).name).write_bytes(z.read(item))
    subprocess.run([tool("javac"),'-cp','mapping.jar','-d','.',str(root/'port121/Merge.java')],cwd=d,check=True)
    java('-cp','mapping.jar'+os.pathsep+'.','Merge')
    remap('vanilla.jar','client.jar','official','named')
    remap('vanilla.jar','runtime.jar','official','intermediary')
    for f in d.glob('fabric-*.jar'):remap(f,'named-'+f.name,'intermediary','named',['runtime.jar'])
if __name__=='__main__':setup()
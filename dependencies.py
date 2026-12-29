"""Download only the official Java edition and Fabric development dependencies."""
import concurrent.futures as cf, hashlib, json, time, urllib.request, zipfile
from pathlib import Path
root=Path(__file__).resolve().parent
deps=root.parent/'deps'
deps.mkdir(exist_ok=True)
def read(url):
    for i in range(4):
        try:
            with urllib.request.urlopen(url,timeout=90) as r: return r.read()
        except Exception:
            if i==3: raise
            time.sleep(2+i)
def get(job):
    file,url,sha=job
    target=deps/file
    target.parent.mkdir(exist_ok=True,parents=True)
    if not target.exists() or hashlib.sha1(target.read_bytes()).hexdigest()!=sha:
        buf=read(url)
        if hashlib.sha1(buf).hexdigest()!=sha: raise ValueError('Failed hash '+file)
        target.write_bytes(buf)
    return target
def main():
    m=json.loads(read('https://piston-meta.mojang.com/mc/game/version_manifest_v2.json'))
    v=next(v for v in m['versions'] if v['id']=='26.3')
    spec=json.loads(get(('version.json',v['url'],v['sha1'])).read_bytes())
    c=spec['downloads']['client']
    jobs=[('client.jar',c['url'],c['sha1'])]
    for lib in spec['libraries']:
        a=lib.get('downloads',{}).get('artifact')
        if not a or any(s in a['path'] for s in ['natives-linux','natives-macos','natives-windows-x86','natives-windows-arm64']):continue
        jobs.append(('lib/'+a['path'].split('/')[-1],a['url'],a['sha1']))
    for path in ['fabric-loader/0.19.5/fabric-loader-0.19.5','fabric-api/fabric-api/0.170.0+26.3/fabric-api-0.170.0+26.3','sponge-mixin/0.17.0+mixin.0.8.7/sponge-mixin-0.17.0+mixin.0.8.7']:
        u='https://maven.fabricmc.net/net/fabricmc/'+path+'.jar'
        jobs.append((path.split('/')[0]+'.jar',u,read(u+'.sha1').decode().strip().split()[0]))
    with cf.ThreadPoolExecutor(max_workers=9) as pool:
        futures={pool.submit(get,j):j[0] for j in jobs}
        for f in cf.as_completed(futures):
            if f.exception():raise RuntimeError('Dependency verification failed for '+futures[f]) from f.exception()
    with zipfile.ZipFile(deps/'fabric-api.jar') as z:
        (deps/'api').mkdir(exist_ok=True)
        for s in z.namelist():
            if s.startswith('META-INF/jars/') and s.endswith('.jar'):(deps/'api'/Path(s).name).write_bytes(z.read(s))
    missing=[j[0] for j in jobs if not (deps/j[0]).exists()]
    if missing:raise RuntimeError(missing)
    print('Verified',len(jobs),'dependencies')
if __name__=='__main__':main()

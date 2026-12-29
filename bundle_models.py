"""Append verified redistributable Qwen2.5 weights to a slim Pocket JAR.
Usage: python bundle_models.py --model-store PATH --jar build/Pocket-1.10.0.jar --output PATH
Weights are uncompressed GGUF resources (already quantized). No network or model runtime execution.
"""
import argparse, hashlib, json, pathlib, shutil, zipfile, os

MODELS={
 'tiny':('0.5b','qwen2.5-0.5b.gguf','c5396e06af294bd101b30dce59131a76d2b773e76950acc870eda801d3ab0515',397807936),
 'small':('1.5b','qwen2.5-1.5b.gguf','183715c435899236895da3869489cc30ac241476b4971a20285b1a462818a5b4',986048512),
}
LICENSE=('832dd9e00a68dd83b3c3fb9f5588dad7dcf337a0db50f7d9483f310cd292e92e',11343)
TEMPLATE=('eb4402837c7829a690fa845de4d7f3fd842c2adee476d5341da8a46ea9255175',1482)
SYSTEM=('66b9ea09bd5b7099cbb4fc820f31b575c0366fa439b08245566692c6784e281e',68)
PREFIX='assets/pocket/models/'
def digest(stream):
    h=hashlib.sha256()
    for chunk in iter(lambda:stream.read(4*1024*1024),b''):h.update(chunk)
    return h.hexdigest()
def file_digest(path):
    with path.open('rb') as f:return digest(f)
def verified(store,sha,size):
    path=store/'blobs'/('sha256-'+sha)
    if not path.is_file() or path.stat().st_size!=size or file_digest(path)!=sha:raise ValueError(f"Invalid or missing verified asset {sha}")
    return path
def main():
    ap=argparse.ArgumentParser()
    ap.add_argument('--model-store',type=pathlib.Path,required=True)
    ap.add_argument('--jar',type=pathlib.Path,required=True)
    ap.add_argument('--output',type=pathlib.Path,required=True)
    args=ap.parse_args()
    store=args.model_store.resolve();src=args.jar.resolve();out=args.output.resolve()
    if not src.is_file() or src==out or out.exists():raise ValueError('Output must be a new distinct JAR')
    out.parent.mkdir(parents=True,exist_ok=True)
    stage=out.with_suffix(out.suffix+'.pending')
    if stage.exists():raise ValueError('Existing pending output')
    files={}
    props=[]
    for ident,(tag,name,sha,size) in MODELS.items():
        weight=verified(store,sha,size)
        with weight.open('rb') as f:
            if f.read(4)!=b'GGUF':raise ValueError('Expected GGUF file')
        manifest=store/'manifests'/'registry.ollama.ai'/'library'/'qwen2.5'/tag
        if not manifest.is_file():raise ValueError('Missing upstream manifest')
        meta=json.loads(manifest.read_text(encoding='utf-8'))
        layers=[a for a in meta['layers'] if a['mediaType']=='application/vnd.ollama.image.model']
        if len(layers)!=1 or layers[0]['digest']!='sha256:'+sha or layers[0]['size']!=size:raise ValueError('Upstream model manifest mismatch')
        files[PREFIX+name]=weight
        files[PREFIX+'upstream-manifest-'+tag+'.json']=manifest
        for k,v in [('resource',PREFIX+name),('sha256',sha),('bytes',str(size)),('modelName','qwen2.5:'+tag)]:props.append(f'{ident}.{k}={v}')
    files[PREFIX+'LICENSE-Qwen2.5.txt']=verified(store,*LICENSE)
    files[PREFIX+'upstream-template.txt']=verified(store,*TEMPLATE)
    files[PREFIX+'upstream-system.txt']=verified(store,*SYSTEM)
    notice=(
        "Qwen2.5 instruct models, quantized GGUF distribution by the official Ollama registry. "
        "Models developed by the Qwen team (Alibaba Cloud). Bundled unchanged model weights and upstream license. "
        "See LICENSE-Qwen2.5.txt (Apache License 2.0), upstream manifests and the original model pages: "
        "https://ollama.com/library/qwen2.5:0.5b, https://ollama.com/library/qwen2.5:1.5b and "
        "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct, https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct. "
        "Pocket and Ollama are separate projects; no endorsement implied.\n")
    shutil.copyfile(src,stage)
    try:
        with zipfile.ZipFile(stage,'a',allowZip64=True) as z:
            if set(z.namelist()).intersection(set(files)|{PREFIX+'bundled-models.properties',PREFIX+'MODEL-NOTICE.txt'}):raise ValueError('Weights already exist in input')
            for destination,source in files.items():
                print('Adding',destination,source.stat().st_size,flush=True)
                z.write(source,destination,compress_type=zipfile.ZIP_STORED)
            z.writestr(PREFIX+'bundled-models.properties','\n'.join(props)+'\n',compress_type=zipfile.ZIP_DEFLATED)
            z.writestr(PREFIX+'MODEL-NOTICE.txt',notice,compress_type=zipfile.ZIP_DEFLATED)
            for doc in ('README.md','GUIDE.md','PAIRING.md','ASSISTANT.md','RELAY.md','CALLING.md','CHANGES.md','PRIVACY.md','SECURITY.md'):
                path=pathlib.Path(__file__).resolve().parent/doc
                if path.is_file():z.write(path,'META-INF/pocket/'+doc,compress_type=zipfile.ZIP_DEFLATED)
        with zipfile.ZipFile(stage) as z:
            for ident,(tag,name,sha,size) in MODELS.items():
                i=z.getinfo(PREFIX+name)
                if i.file_size!=size:raise ValueError('JAR model length mismatch')
                with z.open(i) as f:
                    if digest(f)!=sha:raise ValueError('JAR model hash mismatch')
            if z.testzip() is not None:raise ValueError('JAR CRC verification failed')
        stage.replace(out)
        print('VERIFIED full JAR',out,out.stat().st_size,file_digest(out),flush=True)
    except BaseException:
        if stage.exists():stage.unlink()
        raise
if __name__=='__main__':main()

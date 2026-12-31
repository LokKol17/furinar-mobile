import subprocess, sys, json, random, time
from pathlib import Path
import numpy as np
fs=sorted(Path(sys.argv[2]).rglob('*.opus')); random.seed(7)
fs=random.sample(fs,7); out=[]
for f in fs:
    t=time.time()
    r=subprocess.run(['ffmpeg','-v','error','-i',str(f),'-ac','1','-ar','8000','-f','f32le','-'],capture_output=True).stdout
    a=np.frombuffer(r,np.float32); n=200; k=len(a)//n
    db=20*np.log10(np.sqrt((a[:n*k].reshape(n,k)**2).mean(1))+1e-5)
    lin=10**(db/20); lin=lin/lin.max()
    lo,hi=np.percentile(db,8),np.percentile(db,97)
    con=np.clip((db-max(lo,hi-18))/max(hi-max(lo,hi-18),4),0,1)**1.3*.92+.06
    g=np.exp(-(np.arange(-4,5)/2.)**2); g/=g.sum()
    s=lambda v:np.convolve(np.pad(v,4,'edge'),g,'valid').round(3).tolist()
    out.append(dict(nome=f.stem[:34],lin=s(lin),con=s(con)))
    print(f.stem[:40],'| faixa p10-p95 dB: %.1f'%(np.percentile(db,95)-np.percentile(db,10)),'| lin p10 %.2f'%np.percentile(lin,10),'| %.1fs'%(time.time()-t))
w,h=560,64; H=h+34
def curva(v,x0,y): return ' '.join(f"{'L' if i else 'M'}{x0+i*w/199:.1f},{y-h*.85*p:.1f}" for i,p in enumerate(v))
svg=f'<svg xmlns="http://www.w3.org/2000/svg" width="1220" height="{len(out)*H+50}"><rect width="100%" height="100%" fill="#0b1a2b"/><g font-family="Noto Sans" font-size="15" fill="#fff"><text x="20" y="24">Volume direto</text><text x="640" y="24">Com contraste por música</text>'
for i,o in enumerate(out):
    y=50+(i+1)*H-34
    for k,x in (('lin',20),('con',640)): svg+=f'<path d="{curva(o[k],x,y)} L{x+w},{y} L{x},{y}Z" fill="#3da9d6" fill-opacity=".5" stroke="#3da9d6" stroke-width="2.5"/>'
    svg+=f'<text x="20" y="{y+18}" opacity=".7" font-size="13">Música {i+1}</text>'
Path(sys.argv[1]).write_text(svg+'</g></svg>')

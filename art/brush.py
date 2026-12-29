"""Drawing helpers. All sprites use a native pixel grid and procedural colours."""
from PIL import Image, ImageDraw, ImageChops, ImageFont
import numpy as np
from random import Random
from math import cos, sin, pi
from pathlib import Path

art = Path(__file__).resolve().parents[1]/'src/main/resources/assets/pocket/art'
art.mkdir(exist_ok=True,parents=True)
work = Path(__file__).resolve().parents[2]
nearest = Image.Resampling.NEAREST
W='ffffff'
def rgb(c): return tuple(bytes.fromhex(c)) if isinstance(c,str) else c
rng=Random(1459)
rand=rng.randint
pick=rng.choice
def mix(a,b,t):
    return tuple(round(x*(1-t)+y*t) for x,y in zip(rgb(a),rgb(b)))

class Canvas:
    """Coordinates use design units. Rasterize curves at a finer grid than the layout."""
    def __init__(self,w,h,*stops,scale=2):
        self.s=scale
        self.im=Image.new('RGB',(w*scale,h*scale))
        self.w,self.h=w,h
        self.d=ImageDraw.Draw(self.im)
        for (y0,c0),(y1,c1) in zip(stops,stops[1:]):
            for y in range(y0*scale,(y1+1)*scale):
                self.d.line((0,y,w*scale,y),fill=mix(c0,c1,min(1,(y/scale-y0)/(y1-y0))))
    def sample(self,x,y):
        return self.im.getpixel((x*self.s,y*self.s))
    def bounds(self,x,y,r,t):
        s=self.s
        return x*s,y*s,(r+1)*s-1,(t+1)*s-1
    def b(self,x,y,r,t,c,rad=0):
        rect=self.bounds(x,y,r,t)
        if rad: self.d.rounded_rectangle(rect,rad*self.s,fill=rgb(c))
        else: self.d.rectangle(rect,fill=rgb(c))
    def p(self,c,*xy):
        coords=tuple(int(v*self.s) for v in xy)
        self.d.polygon(coords,fill=rgb(c))
        if self.s>1:self.d.line(coords+coords[:2],fill=rgb(c),width=self.s)
    def l(self,c,w,*xy):
        self.d.line(tuple(round(v*self.s) for v in xy),fill=rgb(c),width=w*self.s)
    def o(self,x,y,w,h,c): self.d.ellipse(self.bounds(x-w,y-h,x+w,y+h),fill=rgb(c))
    def star(self,x,y,c,size=2):
        self.b(x-size+1,y,x+size-1,y,c)
        self.b(x,y-size,x,y+size,c)
        self.b(x,y,x,y,W)
    def glow(self,x,y,r,col,ratio=1):
        yy,xx=np.ogrid[:self.im.height,:self.im.width]
        light=np.exp(-((xx/self.s-x)**2+((yy/self.s-y)*ratio)**2)/r**2)
        arr=np.asarray(self.im).astype(float)+light[:,:,None]*np.array(rgb(col))
        self.im.paste(Image.fromarray(np.clip(arr,0,255).astype(np.uint8)))
    def save(self,name,square=False):
        from detail import decorate
        pic=self.im.resize((self.w*4,self.h*4),nearest)
        decorate(pic,name,square)
        pic=pic.convert('RGBA')
        if square and name in {'facetime','phone','clock','contacts','camera','library','settings','appstore','messages','railrunners'}:
            mask=Image.new('L',(384,384),0)
            dm=ImageDraw.Draw(mask)
            dm.rounded_rectangle((0,0,383,383),radius=92,fill=255)
            mask=mask.resize(pic.size,Image.Resampling.LANCZOS)
            # Bright bevel and a slim bottom edge.
            lip=Image.new('L',mask.size,0)
            lip.paste(mask,(0,4))
            light=ImageChops.subtract(mask,lip)
            lip.paste(0,(0,0,*mask.size))
            lip.paste(mask,(0,-6))
            shade=ImageChops.subtract(mask,lip)
            pic.paste((255,255,255,255),(0,0,*pic.size),light.point(lambda i:i//17))
            pic.paste((22,8,41,255),(0,0,*pic.size),shade.point(lambda i:i//20))
            pic.putalpha(mask)
        pic.save(art/(name+'.png'),optimize=True)
        return pic

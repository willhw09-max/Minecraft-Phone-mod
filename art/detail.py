"""Final-resolution pixel details, all coordinates in actual output pixels."""
from brush import ImageDraw, Random, mix, rgb
from math import cos, sin, pi

def decorate(pic,name,square):
    d=ImageDraw.Draw(pic)
    rng=Random(471)
    r=rng.randint
    pick=rng.choice
    def box(x,y,w,h,c):
        d.rectangle((x,y,x+w-1,y+h-1),fill=rgb(c))
    def line(c,w,*xy):
        d.line(xy,fill=rgb(c),width=w)
    def sparkle(x,y,size=4,color='fffaba'):
        box(x-size+1,y,2*size,2,color)
        box(x,y-size-1,2,2*size+4,color)
        box(x-1,y-1,4,4,'ffffff')
    def stroke(x,y,w,h,c,t):
        box(x,y,w,h,mix(pic.getpixel((x,y)),c,t))
    if square:
        # Angle-dependent light over the top lip. The symbol stays high contrast.
        for y in range(5,21):
            x1=44-2*y
            c=pic.getpixel((x1,y))
            if name in ('facetime','phone','settings','appstore','messages','camera','contacts','library'):
                box(x1,y,191-2*x1,1,mix(c,'f4fffb',.055*(21-y)/15))
        if name=='contacts':
            for x in [78,106]:box(x,73,3,3,'fce9c3')
            box(75,47,23,3,'714335')
            box(102,47,8,3,'714335')
        elif name=='clock':
            for i in range(60):
                if i%5:
                    t=i*pi/30
                    x=round(94+43*cos(t))
                    y=round(102+43*sin(t))
                    box(x,y,2,2,'a0a5bf')
            box(92,101,4,4,'bf5c1d')
        elif name=='camera':
            for t in [.24,.66,1.18,1.64,1.99,2.86]:
                x=round(94+35*cos(t*pi))
                y=round(102+35*sin(t*pi))
                box(x,y,3,3,'d9ebf5')
            line('70bbe8',2,109,95,111,99,111,104)
            box(85,88,4,4,'ffffff')
            box(139,71,15,3,'fff4cf')
        elif name=='library':
            box(76,80,19,4,'d4f3ff')
            box(82,76,6,4,'d4f3ff')
            box(88,78,3,3,'d4f3ff')
        elif name=='settings':
            d.arc((65,65,130,130),207,297,fill='#e3ebf8',width=3)
        elif name=='appstore':
            for x in [65,120]:box(x,68,5,6,'c2dcff')
        elif name=='craftle':
            for i in range(9):
                x=4*(5+i%3*13)
                y=4*(5+i//3*13)
                box(x+8,y+4,8,3,'fff4a2')
                box(x+6,y+7,4,4,'fff4a2')
        elif name=='checkers':
            box(69,89,4,4,'edffea')
            box(109,89,4,4,'edffea')
            sparkle(92,20,3)
        elif name=='chess':
            for x,y in [(93,38),(110,50),(115,62),(116,71),(118,85),(114,94)]:
                box(x,y,7,3,'ffb84b')
            box(73,57,4,4,'ffed98')
        elif name=='fencewars':
            for x in [57,118]:box(x,85,4,4,'fff7ec')
            for x in [23,155]:
                for y in [27,147]:box(x,y,5,5,'ffe6a4')
        elif name=='flappycluck':
            line('d2cfe5',3,59,78,76,89,86,90)
            box(109,93,8,2,'ffded3')
            box(144,86,11,2,'ffef9d')
        elif name=='shipwrecked':
            line('ffd074',2,90,123,110,114,129,100)
            for x,y in [(22,113),(38,130),(129,119),(158,94),(167,78)]:
                box(x,y-4,4,4,'edfcff')
            box(63,150,20,2,'56c5ef')
            box(115,157,13,2,'6ed5f7')
        elif name=='slimetrail':
            for x,y in [(110,61),(145,61)]:box(x,y,4,4,'ffffd8')
            box(113,35,22,2,'ecffae')
            sparkle(76,138,3,'caff3c')
        elif name=='pixelpaddle':
            for i in range(60):
                x,y=r(8,181),r(11,181)
                if max(pic.getpixel((x,y)))<68:stroke(x,y,2,2,'759bea',.24)
        elif name=='railrunners':
            for x in [8,120]:
                line('b0cae6',2,x+14,52,x+23,42)
                box(x+34,50,12,2,'bcddf5')
            box(88,147,8,3,'45c1cd')
        elif name=='8blockpool':
            d.arc((32,40,154,149),27,75,fill='#484660',width=3)
            d.arc((42,39,147,129),242,290,fill='#60547b',width=3)
        elif name=='stonepaperscissors':
            box(50,100,10,3,'e9daea')
            box(45,105,5,2,'ded4e7')
            for x in (114,156):d.arc((x-17,125,x+15,156),192,306,fill='#ff8b8a',width=2)
        return
    if name=='nightwatch':
        for i in range(1050):
            x=r(0,716)
            y=r(8,625)
            if (x-225)**2+(y-384)**2<75**2:continue
            red,green,blue=pic.getpixel((x,y))
            if blue>red*1.55 and blue<140:
                stroke(x,y,r(1,2),r(1,2),'b1cdff',rng.uniform(.12,.5))
        for x,y in [(139,285),(269,440),(483,207),(536,124),(654,325),(449,554)]:
            sparkle(x,y,4,'cbe2ff')
        for x,y in [(624,788),(521,791),(534,744),(640,790),(555,791)]:
            box(x+2,y+1,2,14,'8b4f4e')
            box(x-3,y+6,13,2,'8b4f4e')
        for i in range(165):
            x,y=r(5,712),r(865,1277)
            if 130<x<476 and y<1064:continue
            line(pick(['c49fb8','c7be71','626fa1']),2,x,y,x+r(-5,5),y-11)
            if i%6==1:box(x-2,y-16,4,5,'ffe894')
        for x in (189,333):
            box(x+9,818,6,6,'ffffff')
            box(x+20,835,5,4,'8c87ba')
            box(x+6,854,8,2,'ffd8bc')
        for x in (159,406):
            box(x,804,5,5,'79eee4')
            box(x+1,804,3,3,'f6fffb')
        for x in (213,235,314,338):
            box(x,760,7,4,'a7ffdf')
            box(x,764,7,2,'097f91')
        line('defffe',3,289,992,351,960,376,949)
        line('5ce2de',2,303,993,345,972)
        sparkle(322,972,5,'affffd')
        sparkle(277,765,4,'ffdd6f')
        for x,y in [(171,877),(186,879),(198,885),(381,875),(390,865),(366,882)]:
            line('bcb4de',2,x,y,x+5,y+2)
    elif name=='creeper':
        # Mineral flecks on the broad moss tiles and reflections in both eyes.
        for i in range(820):
            x,y=r(1,713),r(2,1275)
            if 49<x<668 and 419<y<924:continue
            stroke(x,y,r(3,13),r(3,10),pick(['0b5434','e4fd65']),.11)
        for x in (72,432):
            box(x+61,551,14,13,'ffffff')
            box(x+76,566,7,5,'ffffff')
            box(x+128,612,8,6,'ffee87')
            box(x+134,606,4,3,'fff4af')
        for x,y in [(166,768),(523,762),(255,781),(452,782)]:
            box(x+6,y+8,5,9,'fffef4')
        for x,y in [(274,865),(287,862),(303,862)]:
            box(x,y,9,4,'ee806f')

"""Amber at the water's edge. Stage a low-angle scene from shaded planes."""
from brush import *
rng.seed(7234)
a=Canvas(180,320,(0,'f2976b'),(54,'f6ab72'),(105,'ffd183'),(148,'ffed9c'),
         (187,'ffe9a7'),(250,'987958'),(251,'0b5150'),(266,'24917e'),
         (280,'3497ac'),(319,'175797'),scale=4)
p,b=a.p,a.b
def plane(points,top,bottom=None,axis=1):
    """A flat or smoothly shaded face with clean pixel edges."""
    coords=[(round(x*4),round(y*4)) for x,y in points]
    x0=min(x for x,y in coords)
    x1=max(x for x,y in coords)
    y0=min(y for x,y in coords)
    y1=max(y for x,y in coords)
    if not bottom or top==bottom:
        a.d.polygon(coords,fill=rgb(top))
        return
    w,h=x1-x0+1,y1-y0+1
    mask=Image.new('L',(w,h),0)
    ImageDraw.Draw(mask).polygon([(x-x0,y-y0) for x,y in coords],fill=255)
    u=np.linspace(0,1,w if axis==0 else h)
    row=(np.array(rgb(top))*(1-u[:,None])+np.array(rgb(bottom))*u[:,None]).astype(np.uint8)
    layer=np.broadcast_to(row[None,:,:] if axis==0 else row[:,None,:],(h,w,3))
    a.im.paste(Image.fromarray(layer),(x0,y0),mask)
def line(c,w,*xy):
    a.d.line(tuple(round(t*4) for t in xy),fill=rgb(c),width=w)
def rect(x,y,w,h,c):
    a.d.rectangle((int(4*x),int(4*y),int(4*(x+w)),int(4*(y+h))),fill=rgb(c))
# Sunlight on distant banks of block-shaped clouds.
def cloud(x,y,w,h,offset,slope,c):
    v=w*slope
    plane([(x,y),(x+w,y+v),(x+w,y+h+v),(x,y+h)],mix(c,'fff0b6',.64),c)
    dx=offset*.32
    plane([(x,y+h),(x+w,y+h+v),(x+w-dx,y+h+v+offset*.78),(x-dx,y+h+offset*.78)],
          mix(c,'ac6357',.53),mix(c,'c6805a',.54))
    if x>150:
        plane([(x,y),(x+6,y-9),(x+6,y+h-9),(x,y+h)],'ffe4a6',c)
cloud(-12,40,66,12,58,.052,'ffd49c')
cloud(48,53,64,12,51,.07,'f6bc85')
cloud(99,80,30,8,29,.054,'ffd395')
cloud(174,91,27,9,21,-.21,'ffe2ab')
cloud(-12,130,79,4,23,.022,'fff5ba')
cloud(88,126,75,5,17,.022,'ffedac')
cloud(158,141,43,4,14,.025,'ffe799')
# Distant misty layers of swamp.
for x in range(-4,199,5):
    y=rand(166,182)
    rect(x,y,rand(8,18),251-y,'a2904c')
for x in range(-8,188,6):
    y=rand(185,202)
    rect(x,y,18,251-y,pick(['64652d','757034','756c35','69682e']))
def trunk(x,y,w,light):
    # Vertical strips of bark of unequal length, broad shadows under the crown.
    face=mix('33271f','897044',light)
    rect(x,y,w,251-y,face)
    rect(x+w*.75,y,w*.25,251-y,mix(face,'171d14',.5))
    for _ in range(int(2*w*(251-y)/7)):
        xx=x+rand(0,int(w*3))/3
        yy=rand(y,249)
        c=mix(face,pick(['211a12','2d211a','af7751']),rng.uniform(.19,.59))
        rect(xx,yy,rng.choice([.25,.5,.75,1.25]),min(251-yy,rand(2,12)),c)
    for i in range(7):
        xx=x+rand(0,max(1,int(w)-3))
        yy=rand(y,248)
        rect(xx,yy,2,.5,mix(face,'241f16',.5))
for x in range(-6,188,9):
    trunk(x,rand(177,222),rand(4,8),rng.uniform(.33,.57))
def crown(x,y,w,h,level):
    dx,dy=rand(3,8),rand(4,8)
    c=mix('303515','a2a035',level)
    other=mix(c,'1d2514',.35)
    plane([(x,y),(x+w,y),(x+w,y+h),(x,y+h)],mix(c,'bbb341',.18),c)
    plane([(x+w,y),(x+w+dx,y+dy),(x+w+dx,y+h+dy),(x+w,y+h)],c,other,0)
    plane([(x,y+h),(x+w,y+h),(x+w+dx,y+dy+h),(x+dx,y+dy+h)],'313516','222711')
    line(mix(c,'ffe864',.22),1,x,y,x+w,y)
def vine(x,y,length,width,light):
    # Branches and irregular leaf pairs. The background peeks through.
    colors=['39371e','46471d','565920','6f7527','858c2c','a4a537','c2bd43']
    primary=colors[light]
    yy=y
    xx=x
    for j in range(length):
        offset=rng.uniform(-.65,.65)
        xx=xx*.65+(x+offset)*.35
        if yy>=251:break
        rect(xx,yy,.55,1.35,mix(primary,'141d17',.25))
        for t in range(width):
            if rand(0,10)<2: continue
            u=xx+(t-width*.5)*1.2+offset*.8
            v=yy+rand(-2,2)*.38
            c=colors[max(0,min(6,light+rand(-2,1)))]
            s=rng.uniform(.53,1.6)
            rect(u,v,s,s,c)
            if rand(0,3)==1:
                rect(u+.25,v,s*.53,s*.35,mix(c,'f2df78',.25))
        yy+=1
for x,y,w in [(8,168,7),(32,181,6),(76,161,9),(101,159,8),(118,169,5),(151,184,8),(170,196,9)]:
    trunk(x,y,w,.45)
for x in range(-7,187,11):
    y=int(153+15*abs(x-90)/90+rand(-7,7))
    crown(x,y,rand(13,25),rand(23,40),.27)
    for _ in range(2):vine(x+rand(0,11),y+19,rand(33,68),rand(3,5),2)
for x,y,w,h in [(-9,166,26,27),(18,156,18,27),(33,154,21,20),(48,132,24,27),
                (61,124,34,24),(84,120,27,29),(104,127,32,28),(126,142,24,24),
                (144,154,27,28),(162,161,23,24),(67,150,20,15),(98,143,17,18),(126,151,19,13)]:
    crown(x,y,w,h,rng.uniform(.32,.65))
    for _ in range(rand(1,3)):
        xx=x+rand(0,w)
        vine(xx,y+h-2,rand(28,70),rand(2,5),rand(2,3))
for x,y,w,h in [(37,144,23,21),(52,136,19,24),(68,125,28,29),(89,127,24,23),
                (103,134,21,18),(115,145,23,15),(43,159,12,19)]:
    crown(x,y,w,h,rng.uniform(.31,.53))
for x,y,w in [(2,211,9),(24,221,7),(95,178,8),(118,216,6),(149,219,12),(169,207,9)]:
    trunk(x,y,w,.36)
for x,y,h,w,t in [(3,172,71,5,3),(14,165,45,4,3),(21,177,50,6,3),(36,170,64,3,3),
                (48,164,57,4,4),(58,158,55,6,3),(61,155,59,3,4),
                (71,144,43,4,3),(80,138,41,6,4),(85,152,57,4,4),
                (93,139,47,5,4),(104,141,51,5,3),(108,151,65,4,4),
                (127,160,44,7,3),(123,165,38,3,3),(142,166,71,4,3),
                (161,175,71,6,3),(171,172,50,4,2)]:
    vine(x,y,h,w,t)
    vine(x+2,y+3,int(h*.76),max(1,w-1),t)
# Golden haze behind the leaves, with the darkest values beside the waterline.
yy,xx=np.ogrid[:1280,:720]
x,y=xx/4,yy/4
amount=(.19+.39*(abs(x-90)/90)**2)*np.exp(-((y-134)/49)**2)
amount+=.07*np.exp(-((y-190)/60)**2)
amount[1004:]=0
a.im.paste(Image.fromarray(np.uint8(np.asarray(a.im)*(1-amount[:,:,None])+np.array([255,230,120])*amount[:,:,None])))
# Blue-green shallows and soft, square bands of light under the surface.
for j in range(190):
    x=rng.uniform(-3,180)
    y=rng.uniform(252,320)
    c=a.sample(max(0,int(x)),int(y))
    rect(x,y,rand(2,16),rand(1,4),mix(c,pick(['42d7c1','008565','364576']),rng.uniform(.035,.13)))
for x,y in [(18,254),(29,257),(115,255),(167,254),(10,269),(138,265)]:
    plane([(x,y),(x+6,y),(x+8,y+.9),(x+1,y+1.3)],'5e8026','355625')
for x in [9,12,128,143,155,158]:
    rect(x,252+rand(1,3),.8,2,'79902c')
# Water lily at the lower right, and a low sun-washed floating timber.
for x,y,w,h in [(144,290,45,15),(169,265,20,6),(122,280,14,3)]:
    plane([(x,y),(x+w,y),(x+w*1.24,y+h),(x-w*.2,y+h)],'82972d','587b24')
    plane([(x-w*.2,y+h),(x+w*1.24,y+h),(x+w*1.25,y+h+1),(x-w*.2,y+h+1)],'325526')
    plane([(x+w*.44,y+h*.6),(x+w*.72,y+h),(x+w*.5,y+h)],'238597')
for i in range(16):
    x=rand(117,170)
    rect(x,rand(291,313),rand(1,5),rand(6,18),pick(['1b6ca0','2575a5','2675a7','20709c']))
plane([(9,269),(97,268),(111,280),(-4,283)],'863c2d','b65e37')
plane([(11,269),(93,268),(106,278),(0,280)],'bf6344','e28257')
plane([(-4,283),(111,280),(111,293),(-6,297)],'9d6736','713d20')
plane([(7,269),(17,269),(5,282),(-3,283)],'ffcb70','d18845')
for i in range(48):
    x=rng.uniform(10,90)
    y=rng.uniform(269,279)
    line(pick(['bc6441','e88658','90432f','e58b61']),rand(1,4),x,y,x+rand(3,11),y-.22)
for i in range(28):
    x=rng.uniform(0,99)
    y=rand(284,291)
    line(pick(['95572d','733c21','a06534']),rand(1,5),x,y,x+rand(3,12),y-.36)
line('ffb568',2,0,282,108,279)
# Marigold is a leap away from the floating timber, in three-quarter view.
plane([(44,253),(109,252),(118,256),(89,258),(53,257)],'0f544b','196961')
plane([(52,254),(83,254),(92,257),(59,256)],'835235','427453')
line('61a987',2,55,257,67,257.5)
line('49907e',3,88,259.5,101,259)
line('59947e',2,40,256,46,256)
def solid(x,y,w,h,dx,dy,colors,rise=0):
    front,top,side=colors
    A=(x,y)
    B=(x+w,y+rise)
    C=(x+w,y+h+rise)
    D=(x,y+h)
    E=(x+dx,y-dy)
    F=(x+w+dx,y+rise-dy)
    G=(x+w+dx,y+rise+h-dy)
    plane([A,B,C,D],*front)
    plane([A,E,F,B],*top)
    plane([B,F,G,C],*side)
    line(mix(top[0],'fff8c4',.24),2,*A,*B)
    line(mix(side[0],'ffd78c',.16),1,*B,*C)
warm=(('d66b32','9e401e'),('ffae58','ffc86b'),('994021','562413'))
amber=(('e27c3d','bf5325'),('fdc573','ffac54'),('853118','481a14'))
cream=(('ffd991','eb934c'),('ffe8aa','ffd277'),('b2572c','833921'))
# Rear limbs angled to either side.
for x,y in [(43,246),(97,249)]:
    for k in range(3):
        plane([(x+k*3,y+2),(x+8+k*3,y+3),(x+11+k*3,y+6),(x+1+k*3,y+5)],'f19147','9e431d')
solid(46,238,13,11,6,5,warm,.7)
solid(88,230,17,20,8,7,warm,1)
solid(90,238,16,13,7,4,amber,.8)
# Low belly, warm light under the jaw, and visible throat.
solid(55,229,36,21,14,11,warm,2.1)
solid(51,236,32,16,12,7,cream,2)
plane([(51,233),(82,234.5),(84,240),(51,239)],'2f100a','632613')
plane([(51,236),(83,238),(82,242),(53,241)],'823716','d88c43')
plane([(55,241),(77,242),(78,249),(60,249)],'ffe2a2','ffd28a')
# Forelimbs and splayed toes.
for x,y in [(44,242),(82,245)]:
    plane([(x,y),(x+9,y+.8),(x+7,y+13),(x-2,y+12)],'e57e36','aa421c')
    plane([(x,y),(x+4,y-6),(x+12,y-5),(x+9,y+.8)],'ffaf55','ffd379')
    plane([(x+9,y+.8),(x+12,y-5),(x+10,y+8),(x+7,y+13)],'834223','5b2716')
    for k in range(3):
        u=x-4+k*3.1
        v=y+8.25+k*1.6
        plane([(u,v),(u+6,v+.3),(u+10.5,v+3.1),(u+2,v+3)],'bd5e31','8e4026')
        line('632e20',2,u+2,v+3,u+10.5,v+3.1)
# Broad cuboid jaw and shaded, recessed mouth.
solid(52,229,31,7,15,10,(('bc562a','95401d'),('8c3b20','a25225'),('6b2d19','482117')),1.8)
plane([(52,231),(84,232),(97,220),(98,224),(83,236),(61,235),(59,234),(52,234)],'351616','280e0a')
solid(50,220,34,10,15,10,amber,2)
plane([(50,225),(56,225.3),(56,229.8),(50,229.5)],'a94824','91381c')
plane([(77,226.6),(84,227),(84,232),(77,231.5)],'a94824','91381c')
plane([(60,229.8),(75,230.6),(75,234.7),(61,234)],'cc5b29','9b401a')
plane([(61,234),(75,234.7),(75,237.3),(61,236.7)],'974324','763119')
for x,y in [(63,219),(71,219.5)]:
    plane([(x,y),(x+1.7,y+.2),(x+2.6,y-.6),(x+.9,y-.8)],'bd5426')
# Raised eyes, black horizontal pupils, golden sclera, slim reflected light.
for x,y in [(53,208),(73,209.5)]:
    solid(x,y,13.5,11.6,6,4,amber,.8)
    plane([(x,y+5.2),(x+13.5,y+6),(x+13.5,y+11.6),(x,y+10.8)],'ffdc74','ffc962')
    u=x+(1 if x<60 else 2.5)
    plane([(u,y+5.2),(u+9,y+5.8),(u+9,y+11.2),(u,y+10.8)],'281f1b','1f1317')
    rect(u+.55,y+5.85,1.25,.55,'9f8161')
    plane([(x+13.5,y+6),(x+16.5,y+4),(x+16.5,y+10),(x+13.5,y+11.6)],'723e26','59301c')
# Two darker freckle clusters on the sun-facing knee.
for x,y,w in [(102,232,1.45),(100,234,1),(104,235,.65),(96,224,.75)]:
    rect(x,y,w,w,'c55827')
a.save('frogpond')

"""Generate the item models and their colour-specific 128 × 128 texture atlases."""
import json
from brush import *
item=art.parent/'items'
models=art.parent/'models'/'item'
textures=art.parent/'textures'/'item'
for folder in [item,models,textures]:folder.mkdir(exist_ok=True,parents=True)
def dump(path,obj):path.write_text(json.dumps(obj,indent=2)+'\n',encoding='utf-8')
def face(box):return dict(uv=[n/8 for n in box],texture='#skin')
def cube(start,end,sides):
    return {'from':start,'to':end,'faces':{side:face(box) for side,box in sides.items()}}
rail=(120,0,128,104)
cap=(0,104,60,112)
shade=(72,107,80,111)
buttons=(86,105,95,124)
button_faces=dict.fromkeys(['west','east','up','down','north','south'],shade)
geometry=[
    cube([4.25,1.5,7.5],[11.75,14.5,8.5],dict(north=(0,0,60,104),south=(60,0,120,104),west=rail,east=rail,up=cap,down=(0,112,60,120))),
    cube([8.9,10.55,7.24],[11.25,14,7.5],dict(north=(100,105,119,127),east=shade,west=shade,up=shade,down=shade)),
    cube([11.75,8.8,7.72],[11.9,10.25,8.3],dict(button_faces,east=buttons)),
    cube([4.1,9.95,7.72],[4.25,11.15,8.3],dict(button_faces,west=buttons)),
    cube([4.1,8.4,7.72],[4.25,9.6,8.3],dict(button_faces,west=buttons))
]
# The left-hand renderer mirrors horizontal translation and yaw automatically.
pose={'rotation':[18,24,0],'translation':[0,4.85,-0.55],'scale':[0.60,0.60,0.60]}
template={'gui_light':'front','textures':{'particle':'#skin'},'display':{
    'thirdperson_righthand':pose,'thirdperson_lefthand':pose,
    'gui':{'rotation':[0,0,0],'translation':[0,0,0],'scale':[1.1,1.1,1.1]}},'elements':geometry}
dump(models/'handset.json',template)
cases=['d5333e','23c9de','363740','ffc22e','ad85ef','58c994']
# Neutral home screen for observers, independent of the player's private content.
screen=Image.open(art/'frogpond.png').convert('RGBA').resize((54,96),Image.Resampling.BOX)
sd=ImageDraw.Draw(screen)
sd.rounded_rectangle((2,81,51,93),3,fill='#8c9ca2')
for i,name in enumerate(['facetime','phone','contacts','clock','camera','library','craftle','checkers','appstore','messages','settings','railrunners']):
    x=4+(i%4)*12
    y=[8,22,83][i//4]
    sym=Image.open(art/(name+'.png')).resize((9,9),Image.Resampling.BOX)
    screen.alpha_composite(sym,(x,y))
sd.rectangle((4,3,9,4),fill='white')
sd.rectangle((45,3,49,4),fill='white')
sd.rectangle((20,94,34,94),fill='white')
preview=Image.new('RGB',(6*130,110),'#192137')
for i,c in enumerate(cases):
    name='handset_'+str(i)
    dump(item/(name+'.json'),{'model':{'type':'minecraft:model','model':'pocket:item/'+name}})
    dump(models/(name+'.json'),{'parent':'pocket:item/handset','textures':{'skin':'pocket:item/'+name}})
    dark=mix(c,'05041a',.35)
    trim=mix(c,'ffffff',.27)
    s=Canvas(128,128,(0,trim),(16,c),(82,mix(c,'040519',.07)),(104,dark),(127,c),scale=1)
    b,p,o=s.b,s.p,s.o
    # Back and the two-tone seedling emblem
    b(0,0,1,103,dark)
    b(58,0,59,103,dark)
    b(2,1,57,2,mix(c,W,.4))
    p(mix(c,W,.12),2,3,46,3,2,54)
    b(2,4,2,100,trim)
    b(27,53,31,64,dark,1)
    p(dark,29,54,29,49,33,45,40,45,40,49,36,54)
    p(dark,29,58,23,58,18,53,18,49,23,49,29,55)
    b(28,56,29,62,trim)
    b(31,49,36,50,trim)
    b(21,51,24,52,trim)
    b(60,0,119,103,c)
    b(61,1,118,102,'10101a',3)
    s.im.paste(screen.convert('RGB'),(63,4))
    # Polished side rails, charging port, and buttons
    b(120,0,121,103,dark)
    b(122,0,123,103,c)
    b(124,0,125,103,trim)
    b(126,0,127,103,dark)
    b(0,104,59,111,c)
    b(0,104,59,105,trim)
    b(0,112,59,119,dark)
    b(24,114,35,117,'181c2c',1)
    for dx in [5,9,13,17,41,45,49,53]: b(dx,115,dx+1,116,'222539')
    b(72,107,79,110,dark)
    b(86,105,94,123,trim)
    b(88,106,92,122,c)
    # Raised camera housing and two coated lenses
    b(100,105,118,126,dark)
    b(101,106,117,125,mix(c,'161526',.27))
    for cy in [110,121]:
        o(106,cy,4,4,'8c94aa')
        o(106,cy,3,3,'08102b')
        o(106,cy,2,2,'1e3245')
        b(105,cy-2,106,cy-1,'6c9fd8')
        b(107,cy+1,107,cy+1,'6187ad')
    o(114,111,2,2,'ffedb4')
    o(114,119,1,1,'251e29')
    preview.paste(s.im.crop((0,0,120,104)),(5+i*130,3))
    preview.paste(s.im.crop((100,105,119,127)).resize((19,28),nearest),(9+i*130,7))
    s.im.save(textures/(name+'.png'),optimize=True)
preview.resize((1560,220),nearest).save(work/'cases.png')

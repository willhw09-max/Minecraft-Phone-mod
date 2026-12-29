"""Launcher symbols drawn on a 48-pixel grid."""
from brush import *
rng.seed(581)
all_icons=[]
def tile(c,d):
    global a,b,p,l,o
    a=Canvas(48,48,(0,c),(47,d),scale=4)
    b,p,l,o=a.b,a.p,a.l,a.o
    a.glow(15,8,22,'0a0e0c')
def save(name):
    pic=a.save(name,True)
    all_icons.append(pic)
def show(file='appcontact'):
    out=Image.new('RGB',(5*212,212*((len(all_icons)+4)//5)),'#171929')
    for i,pic in enumerate(all_icons): out.paste(pic,(10+i%5*212,10+i//5*212),pic)
    out.save(work/(file+'.png'))
ink='17172d'
# Video call
tile('60db6b','22b547')
b(8,15,27,31,W,5)
p(W,30,21,38,16,39,16,39,31,38,31,30,26)
o(38,17,1,1,W)
o(38,30,1,1,W)
save('facetime')
# Handset
tile('60db6b','22b547')
p(W,12,15,16,11,18,11,22,18,22,20,19,22,21,26,25,28,28,25,30,25,36,28,36,31,32,35,28,35,22,33,17,29,13,23,12,19)
for x,y in [(16,13),(14,15),(20,18),(30,27),(34,30),(31,32)]:
    o(x,y,2,2,W)
save('phone')
# Contacts notebook
tile('d9be9f','b89773')
for i,c in enumerate(['ff8840','4ddc83','409bf5','a273f4']):
    b(34,7+i*9,43,15+i*9,'745535',2)
    b(34,7+i*9,43,13+i*9,c,2)
b(8,5,38,42,'987551')
b(10,5,37,41,'c4af91')
b(11,4,38,41,'fffcf4')
b(15,9,32,25,'904e35',2)
b(15,9,32,16,'493036',1)
b(16,15,31,24,'d48147')
b(16,14,22,19,'efa465')
b(19,18,21,20,ink)
b(26,18,28,20,ink)
b(22,22,25,22,'804234')
b(29,14,32,16,'493036')
b(15,29,32,30,'a8927a')
b(15,33,26,34,'c5b092')
save('contacts')
# Clock with brass casing
tile('272837','100e18')
b(20,4,27,10,'f0ac2b',1)
b(21,4,25,5,'fff28b')
for radius,color in [(17,'78331c'),(16,'bc5c23'),(15,'ffaf21'),(14,'ffda4e'),(13,'bc6625'),(12,'222550')]:
    o(23,25,radius,radius,color)
for y in range(14,37):
    span=int(max(0,121-(y-25)**2)**.5)
    b(23-span,y,23+span,y,mix('162276','2a57bd',(y-14)/13) if y<27 else mix('fff370','e8861c',(y-27)/9))
for j in range(12):
    x,y=round(23+10*cos(j*pi/6)),round(25+10*sin(j*pi/6))
    b(x,y,x+int(j%3==0),y+int(j%3==0),'f8dd83')
l('ffd532',3,18,22,23,25,23,17)
l('fffa94',1,19,21,23,24,23,17)
o(23,25,2,2,'ffeb62')
a.star(11,15,W,3)
b(17,10,26,10,'fff8aa')
save('clock')
# Camera
tile('e2e6ef','989bac')
b(9,12,15,16,'282d41',1)
b(16,9,30,17,'222433',3)
b(5,14,42,36,'101425',4)
b(5,14,42,22,'313546',3)
b(7,15,16,15,'586274')
b(34,17,39,19,'ffe462',1)
for radius,color in [(11,'0d111d'),(10,'c9d6ea'),(9,'73899d'),(8,'0b1227'),(6,'182e58'),(4,'226593'),(3,'13305d')]:
    o(23,25,radius,radius,color)
b(20,21,22,23,'b6f6ff',1)
b(26,28,27,29,'6cd1ee')
b(34,31,38,32,'3b4659')
save('camera')
# Instant photos
tile('ffbc75','e65a32')
for x,y,angle,sky in [(7,9,11,'5569c0'),(12,13,-8,'53b8fc')]:
    paper=Image.new('RGBA',(30,25),(0,0,0,0))
    d=ImageDraw.Draw(paper)
    d.rounded_rectangle((0,1,29,24),2,'#b34e42')
    d.rounded_rectangle((0,0,29,23),2,'white')
    d.rectangle((2,2,27,20),'#'+sky)
    d.ellipse((17,4,23,10),'#ffe761')
    d.polygon((2,15,9,11,14,12,26,19,2,20),'#8cce58')
    d.polygon((8,20,13,16,20,14,27,15,27,20),'#299c61')
    paper=paper.resize((30*a.s,25*a.s),nearest).rotate(angle,nearest,expand=True)
    a.im.paste(paper,(x*a.s-(paper.width-30*a.s)//2,y*a.s-(paper.height-25*a.s)//2),paper)
save('library')
# App store bag with download arrow
tile('429ff9','1545ea')
for dy,c in [(2,'164fc5'),(0,W)]:
    o(23,16+dy,8,9,c)
    o(23,16+dy,5,6,'3e95f6')
    b(9,15+dy,38,38+dy,c,4)
b(21,19,25,27,'2760eb')
p('2760eb',15,25,31,25,23,33)
save('appstore')
# Messages
tile('60db6b','22b547')
p(W,12,28,9,38,21,35)
o(23,23,14,14,W)
for x in [17,23,29]: o(x,23,1.5,1.5,'30c45a')
save('messages')
# Settings
tile('999eaa','485060')
for dy,c in [(0,'faffff')]:
    for j in range(6):
        t=pi*j/3+pi/2
        x,y=round(24+12*cos(t)),round(24+12*sin(t))
        pts=[(round(x+u*cos(t)-v*sin(t)),round(y+u*sin(t)+v*cos(t))+dy) for u,v in [(-4,-4),(3,-3),(3,3),(-4,4)]]
        p(c,*sum([list(pt) for pt in pts],[]))
    o(24,24+dy,13,13,c)
o(24,24,5,5,'6d7788')
save('settings')
show('systemicons')

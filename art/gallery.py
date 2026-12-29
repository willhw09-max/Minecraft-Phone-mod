"""Regenerate all phone graphics. Preview sheet is not bundled in the mod."""
import sys
import pond, night, moss, games
if '--art-only' not in sys.argv:import handset
from brush import *
def image(name):return Image.open(art/(name+'.png')).convert('RGBA')
sheet=Image.new('RGB',(1510,978),'#15182b')
for i,name in enumerate(['frogpond','nightwatch','creeper']):
    sheet.paste(image(name).resize((360,640),Image.Resampling.BOX),(18+371*i,18))
test=image('frogpond').resize((360,640),nearest)
ui=Image.new('RGBA',test.size)
d=ImageDraw.Draw(ui)
d.rounded_rectangle((12,537,347,621),22,fill=(248,250,255,78))
d.rounded_rectangle((135,507,225,531),12,fill=(28,42,50,106))
test.alpha_composite(ui)
d=ImageDraw.Draw(test)
font=ImageFont.load_default(size=10)
def label(x,y,name): d.text((x,y),name,fill='white',anchor='mt',font=font,stroke_width=1,stroke_fill='#443a4c')
label(180,515,'Search')
for j,name in enumerate(['FaceTime','Phone','Contacts','Craftle','Checkers','Chess','Fence Wars','Flappy Cluck','Shipwrecked','Slime Trail','Clock','Pixel Paddle','Camera','Library','','','App Store','Settings','Messages','Rail Runners']):
    if not name:continue
    x=round(360*(.153+.231*(j%4))) if j<16 else 60+j%4*80
    y=round(640*(.151+.1333*(j//4))) if j<16 else 580
    icon=image(name.lower().replace(' ','')).resize((60,60),nearest)
    test.alpha_composite(icon,(x-30,y-30))
    if j<16:label(x,y+34,name)
sheet.paste(test,(1131,18))
for j,im in enumerate(games.all_icons):
    x=100+j%10*145
    y=738+142*(j//10)
    icon=im.resize((96,96),Image.Resampling.BOX)
    sheet.paste(icon,(x-48,y-48),icon)
sheet.save(work/'phone-art.png')

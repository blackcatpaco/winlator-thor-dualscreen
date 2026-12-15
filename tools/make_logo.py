# Draws docs/logo.png and the app icons from the bundled OFL fonts (no game art).
# Usage: python3 tools/make_logo.py docs [app/src/main/res]
import random, math
from PIL import Image, ImageDraw, ImageFont, ImageFilter
import os
A=os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'app', 'src', 'main', 'assets', 'thor') + os.sep
NIX=A+'NixieOne-Regular.ttf'; VT=A+'VT323-Regular.ttf'
BG=(8,10,12); WHITE=(232,226,208); GREEN=(109,255,168); AMBER=(255,176,58)

def stars(img, n, seed=7):
    d=ImageDraw.Draw(img); r=random.Random(seed); w,h=img.size
    for _ in range(n):
        x,y=r.randrange(w),r.randrange(h); b=r.randrange(60,200)
        d.point((x,y),fill=(b,b,b))
        if r.random()<0.04: d.ellipse((x-1,y-1,x+1,y+1),fill=(b,b,b))

def dish(d, cx, cy, s, col, width):
    # radio telescope: upward-opening bowl, feed above, pedestal below. (cx, cy) = bowl rim centre.
    d.arc((cx-s, cy-s, cx+s, cy+s), 15, 165, fill=col, width=width)
    rim=s*math.sin(math.radians(15))
    lx, rx = cx-s*math.cos(math.radians(15)), cx+s*math.cos(math.radians(15))
    fy=cy-s*0.55
    d.line((lx, cy+rim, cx, fy), fill=col, width=max(1,width-1))
    d.line((rx, cy+rim, cx, fy), fill=col, width=max(1,width-1))
    d.ellipse((cx-width*1.5, fy-width*1.5, cx+width*1.5, fy+width*1.5), fill=col)
    by=cy+s
    d.line((cx, by, cx, by+s*0.55), fill=col, width=width)
    d.line((cx-s*0.55, by+s*0.55, cx+s*0.55, by+s*0.55), fill=col, width=width)
    for i,rad in enumerate((0.35,0.6,0.85)):
        R=s*rad
        d.arc((cx-R, fy-R, cx+R, fy+R), 240, 300, fill=col, width=max(1,width-i))

def glow(img, layer, radius):
    g=layer.filter(ImageFilter.GaussianBlur(radius))
    img.alpha_composite(g); img.alpha_composite(layer)

def logo(W=1600,H=640, out='logo.png'):
    img=Image.new('RGBA',(W,H),BG+(255,)); stars(img, 900)
    lay=Image.new('RGBA',(W,H),(0,0,0,0)); d=ImageDraw.Draw(lay)
    title='VOICES OF THE VOID'
    size=140
    while True:
        f=ImageFont.truetype(NIX, size); sp=size*0.12
        widths=[d.textlength(c,font=f) for c in title]; tw=sum(widths)+sp*(len(title)-1)
        if tw<=W-200: break
        size-=4
    x=(W-tw)/2; y=120
    for c,wd in zip(title,widths):
        d.text((x,y),c,font=f,fill=WHITE); x+=wd+sp
    # rule with dish in the middle
    ry=360; d.line((180,ry,W/2-80,ry),fill=GREEN,width=3); d.line((W/2+80,ry,W-180,ry),fill=GREEN,width=3)
    dish(d, W/2, ry-40, 44, GREEN, 4)
    f2=ImageFont.truetype(VT, 120); sub='D U A L   S C R E E N'
    sw=d.textlength(sub,font=f2); d.text(((W-sw)/2, 420), sub, font=f2, fill=GREEN)
    glow(img, lay, 10)
    # scanlines
    sl=Image.new('RGBA',(W,H),(0,0,0,0)); sd=ImageDraw.Draw(sl)
    for yy in range(0,H,4): sd.line((0,yy,W,yy),fill=(0,0,0,55))
    img.alpha_composite(sl)
    img.convert('RGB').save(out)

def icon_fg(S=432):
    # adaptive icon foreground: content inside the 66% safe zone
    lay=Image.new('RGBA',(S,S),(0,0,0,0)); d=ImageDraw.Draw(lay)
    dish(d, S/2, S*0.45, S*0.15, GREEN, max(3,S//60))
    f=ImageFont.truetype(VT, int(S*0.13)); t='DUAL'
    out=Image.new('RGBA',(S,S),(0,0,0,0)); glow(out, lay, S/60)
    d2=ImageDraw.Draw(out); tw=d2.textlength(t,font=f)
    d2.text(((S-tw)/2, S*0.685), t, font=f, fill=AMBER)
    return out

def icon_full(S, round_=False):
    img=Image.new('RGBA',(S,S),BG+(255,)); stars(img, S//3, seed=3)
    fg=icon_fg(S*432//288 if False else S).resize((S,S))
    # scale foreground content up for legacy icons (no adaptive crop)
    n=S*5//4; big=icon_fg(n).crop(((n-S)//2,(n-S)//2+S//40,(n-S)//2+S,(n-S)//2+S//40+S))
    img.alpha_composite(big)
    if round_:
        m=Image.new('L',(S,S),0); ImageDraw.Draw(m).ellipse((0,0,S-1,S-1),fill=255)
        r=Image.new('RGBA',(S,S),(0,0,0,0)); r.paste(img,(0,0),m); return r
    m=Image.new('L',(S,S),0); ImageDraw.Draw(m).rounded_rectangle((0,0,S-1,S-1),radius=S//6,fill=255)
    r=Image.new('RGBA',(S,S),(0,0,0,0)); r.paste(img,(0,0),m); return r

import sys
logo(out=sys.argv[1]+'/logo.png')
icon_full(512).save(sys.argv[1]+'/icon-preview.png')
icon_fg(432).save(sys.argv[1]+'/fg-preview.png')

def write_icons(res):
    import os
    legacy={'mdpi':48,'hdpi':72,'xhdpi':96,'xxhdpi':144,'xxxhdpi':192}
    for k,px in legacy.items():
        d=f'{res}/mipmap-{k}'; L=px*108//48
        big=icon_full(px*4); big.resize((px,px),Image.LANCZOS).save(f'{d}/ic_launcher.png')
        icon_full(px*4,True).resize((px,px),Image.LANCZOS).save(f'{d}/ic_launcher_round.png')
        fg=icon_fg(L*2).resize((L,L),Image.LANCZOS); fg.save(f'{d}/ic_launcher_foreground.png')
        bg=Image.new('RGBA',(L,L),BG+(255,)); stars(bg, L//2, seed=3); bg.save(f'{d}/ic_launcher_background.png')
        a=fg.split()[3]; mono=Image.new('RGBA',(L,L),(255,255,255,0)); mono.putalpha(a); mono.save(f'{d}/ic_launcher_monochrome.png')
        t=f'{d}/Thumbs.db'
        if os.path.exists(t): os.remove(t)
if len(sys.argv)>2: write_icons(sys.argv[2])

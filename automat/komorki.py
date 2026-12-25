# komorki.py <pdf> <out.json> [podglad.png] : wykrywa zamknięte komórki, kratki znaków, pola wyboru i kropkowane linie na każdej stronie
import sys,json,re,cv2,numpy as np,pypdfium2 as P,pdfplumber
S=150/72
def grzebien(a,x,y,w,h):
    """Podziałka znaków na dole komórki (np. PESEL, data): zwraca kratki [x,w] w pikselach."""
    d=a[max(y+h//3,y+h-34):y+h-1,x+2:x+w-2]<140; H=d.shape[0]
    if H<8: return []
    for r in range(H-1,3,-1):                      # linia bazowa podziałki
        lin=d[max(r-1,0):r+1].any(0)
        if lin.sum()<40 or lin.mean()>.985: continue
        gora=d[r-6:r-1].sum(0)>=4; xs=[]
        for i in np.flatnonzero(gora):
            if not xs or i-xs[-1][-1]>2: xs.append([i,i])
            else: xs[-1][-1]=i
        xs=[(p+q)/2 for p,q in xs if q-p<4]
        k=[[p+x+2,q-p] for p,q in zip(xs,xs[1:]) if 9<q-p<60 and lin[int(p)+2:int(q)-1].mean()>.85]
        if len(k)>=2: return k
    return []
PTAK="❑☐□❏"
def podkreslenia(a,words,zajete):
    """Rubryki bez ramki: linia z etykietą na początku albo otwarta podziałka znaków (np. CEIDG-1)."""
    H,W=a.shape; c=(a<150).astype(np.uint8)*255; h=cv2.morphologyEx(c,cv2.MORPH_OPEN,np.ones((1,30),np.uint8)); n,_,st,_=cv2.connectedComponentsWithStats(h,connectivity=8); out=[]
    for x,y,w,hh,_ in st[1:]:
        if hh>4 or (hh>1 and w>.8*W) or y<40 or any(q["x"]*W-4<=x and x+w<=(q["x"]+q["w"])*W+4 and q["y"]*H-6<=y<=(q["y"]+q["h"])*H+6 for q in zajete): continue
        d=c[y-9:y-2,x-3:x+w+3]>0; g=np.flatnonzero(d.sum(0)>=6)-3; xs=[]
        for i in g:
            if not xs or i-xs[-1]>3: xs.append(i)
        q=dict(tlo=255,t="",px=(int(w),24),y=(y-25)/H,h=25/H)
        k=[[p,r-p] for p,r in zip(xs,xs[1:]) if 14<r-p<45]
        if len(k)>=2 and k[0][0]<6 and k[-1][0]+k[-1][1]>w-8: out.append(dict(q,x=x/W,w=w/W,k=[[round((x+p)/W,4),round(r/W,4)] for p,r in k])); continue
        if w<70: continue
        x0=max([z["x1"]*S for z in words if x-6<=z["x0"]*S<x+w and y-22<z["bottom"]*S<y+8]+[x-6])+6
        et=" ".join(z["text"] for z in words if x-6<=z["x0"]*S<x+w and y-22<z["bottom"]*S<y+8)
        if x+w-x0>40: out.append(dict(q,x=x0/W,w=(x+w-x0)/W,linia=1,**({"et":et} if et else {})))
    out.sort(key=lambda q:(round(q["y"]*H/8),q["x"])); wyn=[]
    for q in out:                                   # dd-mm-rrrr: sąsiednie podziałki w jednym wierszu to jedna rubryka
        p=wyn[-1] if wyn else None
        if p and "k" in p and "k" in q and abs(p["y"]-q["y"])*H<5 and 0<(q["x"]-p["x"]-p["w"])*W<30: p["k"]+=q["k"]; p["w"]=q["x"]+q["w"]-p["x"]
        else: wyn.append(q)
    return wyn
def strona(pg,pl,linie=""):
    im=pg.render(scale=S,may_draw_forms=True).to_pil().convert("L"); a=np.array(im); H,W=a.shape
    ciemne=(a<150).astype(np.uint8)*255
    h=cv2.morphologyEx(ciemne,cv2.MORPH_OPEN,np.ones((1,16 if linie=="kwadraty" or "tak" in linie else 28),np.uint8)); v=cv2.morphologyEx(ciemne,cv2.MORPH_OPEN,np.ones((14,1),np.uint8))
    lin=cv2.dilate(cv2.bitwise_or(h,v),np.ones((3,3),np.uint8))
    n,lab,st,_=cv2.connectedComponentsWithStats(255-lin,connectivity=4)
    words=pl.extract_words(keep_blank_chars=False,extra_attrs=["size"]) if pl.chars else []
    i=0
    while i+1<len(words):                          # litera z innej czcionki („Nale ż ności”) to nadal ten sam wyraz
        p,q=words[i],words[i+1]
        if -1<q["x0"]-p["x1"]<(1.3 if re.fullmatch("[ąćęłńóśźż]+",p["text"][-1:]+q["text"][:1]) or p["text"][-1:] in "ąćęłńóśźż" or q["text"][:1] in "ąćęłńóśźż" else .7) and abs(q["bottom"]-p["bottom"])<2.5 and (re.match("[ąćęłńóśźżĄĆĘŁŃÓŚŹŻ]",q["text"]) and re.search("[a-zA-Z]$",p["text"]) or re.search("(^|[a-ząćęłńóśźż])[ąćęłńóśźżĄĆĘŁŃÓŚŹŻ]$",p["text"]) and re.match("[a-ząćęłńóśźżA-Z]",q["text"])): words[i:i+2]=[dict(p,text=p["text"]+q["text"],x1=q["x1"],top=min(p["top"],q["top"]),bottom=max(p["bottom"],q["bottom"]))]
        else: i+=1
    znaki=[(c["x0"]*S,c["top"]*S,(c["x1"]-c["x0"])*S,(c["bottom"]-c["top"])*S) for c in pl.chars if c["text"] in PTAK or (c["text"]=="(cid:1)" and "ding" in c["fontname"]) or c["text"]=="\uf0ff"]
    if not znaki and any("kwadrat" in q["text"] for q in words): znaki=[(o["x0"]*S,o["top"]*S,(o["x1"]-o["x0"])*S,(o["bottom"]-o["top"])*S) for o in pl.rects+pl.curves if 5<o["x1"]-o["x0"]<12 and abs(o["x1"]-o["x0"]-o["bottom"]+o["top"])<1.2]
    def opcje(x,y,w,hh):
        P_=sorted([z for z in znaki if x<=z[0]+z[2]/2<=x+w and y<=z[1]+z[3]/2<=y+hh],key=lambda z:(round((z[1]+z[3]/2)/9),z[0])); o=[]
        P_=[z for i,z in enumerate(P_) if not any(abs(z[0]-q[0])<6 and abs(z[1]-q[1])<6 for q in P_[:i])]   # druki z Dziennika Ustaw bywają nałożone na siebie dwa razy
        for i,z in enumerate(P_):
            cy=z[1]+z[3]/2; nx=min([q[0] for q in P_ if q[0]>z[0]+2 and abs(q[1]-z[1])<9] or [x+w])
            t=" ".join(q["text"] for q in words if z[0]+z[2]*.7<q["x0"]*S<nx-2 and abs((q["top"]+q["bottom"])/2*S-cy)<11 and q["text"] not in PTAK and q["text"]!="(cid:1)")
            o.append(dict(x=round(z[0]/W,4),y=round((cy-9)/H,4),w=round(18/W,4),h=round(18/H,4),t=re.sub(r"\s\d{1,3}\.$","",t)))
        return o
    out=[]
    for i in range(1,n):
        x,y,w,hh,ar=st[i]
        if w<11 or hh<11 or w>W*.97 or hh>H*.6 or ar<.55*w*hh: continue
        m=lab[y:y+hh,x:x+w]==i; bg=float(np.median(a[y:y+hh,x:x+w][m]))
        w_k=[q for q in words if x<=((q["x0"]+q["x1"])/2)*S<=x+w and y<=((q["top"]+q["bottom"])/2)*S<=y+hh]
        t=" ".join(q["text"] for q in w_k)
        nn=[q for q in w_k if re.fullmatch(r"\d{1,3}\.",q["text"]) and q["x0"]*S-x<16]
        if len(nn)>2 and all(int(b["text"][:-1])>int(a_["text"][:-1]) for a_,b in zip(nn,nn[1:])):
            # jedna wysoka komórka z wieloma pozycjami (np. PIT-36 część C): dzielimy ją na wiersze
            g=[max(q["top"]*S-3,y) for q in nn]+[y+hh]
            for q,y0,y1 in zip(nn,g,g[1:]):
                op=" ".join(z["text"] for z in words if z["x0"]*S>x+w and y0<=((z["top"]+z["bottom"])/2)*S<y1 and not re.fullmatch(r"\d{1,3}\.|\W",z["text"]))
                out.append(dict(x=x/W,y=y0/H,w=w/W,h=(y1-y0)/H,px=(int(w),int(y1-y0)),tlo=round(bg),t=q["text"],wiersz=op,op=opcje(x,y0,w,y1-y0)))
            continue
        t=re.sub(r"^((zł,?\s*gr|zł|,)\s*)+(?=\d)","",t); t=re.sub(r"^(\d{1,3}) \.\s","\\1. ",t); c=dict(x=x/W,y=y/H,w=w/W,h=hh/H,px=(int(w),int(hh)),tlo=round(bg),t=re.sub(r"\s*(\(cid:1\)|[❑☐□❏\uf0ff])\s*"," ",t).strip())
        if re.search(r"(^| ),( ,)*$|zł|, gr",t): c["kw"]=1
        if (o:=opcje(x,y,w,hh)): c["op"]=o
        elif w>60 and (g:=grzebien(a,x,y,w,hh)): c["k"]=[[round(p/W,4),round(q/W,4)] for p,q in g]
        out.append(c)
    # kropki / podkreślenia
    for q in words:
        if re.fullmatch(r"[.…_ ]{6,}|…{2,}[.…]*",q["text"]) : out.append(dict(x=q["x0"]*S/W,y=(q["bottom"]-11)*S/H,w=(q["x1"]-q["x0"])*S/W,h=11*S/H,px=(0,0),tlo=255,t="",kropki=1))
    if "tak" in linie: out+=podkreslenia(a,words,out)
    # łączenie kratek w rzędy
    out.sort(key=lambda c:(round(c["y"]*H/4),c["x"])); mal=[c for c in out if c["px"][0] and c["px"][0]<=44 and c["px"][1]<=62 and not c["t"]]; inne=[c for c in out if c not in mal]; rz=[]
    for c in sorted(mal,key=lambda c:(c["y"],c["x"])):
        for r in rz:
            o=r[-1]
            if abs(o["y"]-c["y"])*H<5 and 0<=(c["x"]-o["x"]-o["w"])*W<=9 and abs(o["px"][1]-c["px"][1])<6: r.append(c); break
        else: rz.append([c])
    for r in rz:
        c=dict(x=r[0]["x"],y=min(q["y"] for q in r),w=r[-1]["x"]+r[-1]["w"]-r[0]["x"],h=max(q["h"] for q in r),t="",tlo=r[0]["tlo"],px=(0,0))
        if len(r)>1: c["k"]=[[round(q["x"],4),round(q["w"],4)] for q in r]
        else: c["maly"]=1
        inne.append(c)
    inne.sort(key=lambda c:(round(c["y"]*H/10),c["x"]))
    for c in inne:
        for k in "xywh": c[k]=round(c[k],4)
    return im,inne
CID={121:"ó",177:"–",224:"Ł",225:"ł",251:"Ć",252:"ć",260:"Ą",261:"ą",265:"Ę",266:"ę",275:"Ń",276:"ń",285:"Ś",286:"ś",295:"Ź",296:"ź",297:"Ż",298:"ż",561:"і",562:"ї"}
def odkoduj(o):
    """Druki bez tabeli znaków: Arial i Times z Windows mają stałe numery kształtów liter."""
    m=re.fullmatch(r"\(cid:(\d+)\)",o.get("text","")) if re.search("Arial|TimesNewRoman",o.get("fontname","")) else None
    if m: n=int(m[1]); o["text"]=CID.get(n) or (chr(n+29) if 3<=n<=97 else chr(n+502) if 538<=n<=601 else o["text"])
    if o.get("text")=="(cid:837)" or (o.get("text") in ("(cid:1)","\uf06f","\uf0a8","\uf0a3","\uf071") and "ding" in o.get("fontname","")) or (o.get("text") in ("q","ß") and "Wingdings" in o.get("fontname","")): o["text"]="☐"
    return o
def _strony(pdf):
    L=pdfplumber.open(pdf).pages
    for p in L:
        for c in p.chars: odkoduj(c)
        kw={c["fontname"] for c in p.chars if c["text"]=="q" and "CIDFont" in c["fontname"]}-{c["fontname"] for c in p.chars if c["text"] not in "q "}      # bezimienna czcionka z samym „q” to Wingdings, czyli kwadraty
        for c in p.chars:
            if c["text"]=="q" and c["fontname"] in kw: c["text"]="☐"; c["x1"]-=3.2      # odstęp, żeby kwadrat nie skleił się z wyrazem
    return L
def otworz(pdf,marg=0):
    """Strony bez znaków leżących poza kartką (zostają po rozcięciu arkusza)."""
    return [p.dedupe_chars().filter(lambda o,W=p.width,H=p.height:o["x0"]>=marg-.5 and o["x1"]<=W-marg+.5 and -1<=o["top"]<=H) for p in _strony(pdf)]
def wszystko(pdf,linie="",marg=0):
    d=P.PdfDocument(pdf); d.init_forms(); pl=otworz(pdf,marg); return [strona(d[i],pl[i],linie) for i in range(len(d))]
if __name__=="__main__":
    w=wszystko(sys.argv[1]); json.dump([c for _,c in w],open(sys.argv[2],"w"),ensure_ascii=False)
    if len(sys.argv)>3:
        for i,(im,c) in enumerate(w):
            o=cv2.cvtColor(np.array(im),cv2.COLOR_GRAY2BGR); H,W=o.shape[:2]
            for n,q in enumerate(c):
                x,y,ww,hh=int(q["x"]*W),int(q["y"]*H),int(q["w"]*W),int(q["h"]*H); col=(0,0,220) if not q.get("k") else (0,140,0)
                cv2.rectangle(o,(x,y),(x+ww,y+hh),col,2); cv2.putText(o,str(n),(x+ww-9*len(str(n))-4,y+13),0,.45,(200,0,0),1,cv2.LINE_AA)
            cv2.imwrite(sys.argv[3].replace(".png",f"-{i+1}.png"),o)
    print([len(c) for _,c in w])

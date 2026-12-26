import json,urllib.request,urllib.parse,time,re,collections
from concurrent.futures import ThreadPoolExecutor
rows=collections.OrderedDict()
for l in open("/tmp/found.tsv").read().split("\n"):
    if l:
        t,a,s,ms,i,n,u,d=l.split("\t"); rows.setdefault((t,a,int(s),int(ms)),[]).append((i,n,u,int(d)))
bad=re.compile(r"\b(live|remix|cover|karaoke|sped up|slowed|instrumental|acoustic|nightcore|8d)\b",re.I)
import unicodedata
norm=lambda x:re.sub(r"[^\w]+"," ",unicodedata.normalize("NFKD",re.sub(r"[\(\[].*|feat\..*","",x)).lower()).split()
def same(k,x):
    a,b=set(norm(k[1])),set(norm(x[2])); t,n=set(norm(k[0])),set(norm(x[1]))
    return bool(a&b) and (bool(t&n) or not x[1].isascii())
def pick(k,c):
    ok=[x for x in c if same(k,x) and abs(x[3]-k[2])<=5 and not (bad.search(x[1]) and not bad.search(k[0]))]
    return (ok[0],True) if ok else (c[0],False)
def get(u):
    try: return urllib.request.urlopen(urllib.request.Request(u,headers={"User-Agent":"MugiVerse check (github.com/fenrirfen-cell/Mugiverse)"}),timeout=25).read().decode()
    except urllib.error.HTTPError as e: return "HTTP%d"%e.code
    except Exception as e: return "ERR"+str(e)[:40]
res=[]
for k,c in rows.items():
    x,sure=pick(k,c); naive=abs(c[0][3]-k[2])<=4 and not (bad.search(c[0][1]) and not bad.search(k[0]))
    time.sleep(1.2); t0=time.time(); r=get("https://lrclib.net/api/get?"+urllib.parse.urlencode(dict(track_name=k[0],artist_name=k[1],duration=x[3]))); lt=time.time()-t0
    ly="synced" if '"syncedLyrics":"' in r else "plain" if '"plainLyrics":"' in r else "none"
    if ly!="synced":
        time.sleep(1.2)
        r=get("https://lrclib.net/api/search?"+urllib.parse.urlencode(dict(track_name=re.sub(r"\s*[\(\[].*","",k[0]),artist_name=k[1])))
        try:
            m=[q for q in json.loads(r) if abs((q.get("duration") or 0)-x[3])<=3]
            if any(q.get("syncedLyrics") for q in m): ly="synced(search)"
            elif m and any(q.get("instrumental") for q in m): ly="instrumental"
        except Exception: ly+=" "+r[:12]
    res.append(dict(t=k[0],a=k[1],s=k[2],ms=k[3],id=x[0],n=x[1],u=x[2],d=x[3],sure=sure,first=naive,ly=ly,lt=round(lt,2)))
json.dump(res,open("/tmp/res.json","w"))
import sys; print('found'); sys.exit(0) if len(sys.argv)>1 else None
from playwright.sync_api import sync_playwright
HTML="""<html><body><div id=p></div><script>window.S=-9;window.E=0;window.T=0;function onYouTubeIframeAPIReady(){window.P=new YT.Player('p',{width:400,height:225,videoId:'%s',host:'https://www.youtube.com',playerVars:{autoplay:1,playsinline:1,origin:location.origin},events:{onReady:e=>{e.target.mute();e.target.playVideo()},onStateChange:e=>{S=e.data},onError:e=>{E=e.data}}});}</script><script src="https://www.youtube.com/iframe_api"></script></body></html>"""
with sync_playwright() as p:
    b=p.chromium.launch(channel="chrome",args=["--autoplay-policy=no-user-gesture-required"]); 
    for r in res:
        pg=b.new_page(); body=HTML%r["id"]; pg.route("https://mugi.example/**",lambda q:q.fulfill(body=body,content_type="text/html")) 
        try:
            pg.goto("https://mugi.example/"); 
            for _ in range(24):
                pg.wait_for_timeout(500); s=pg.evaluate("[S,E,(window.P&&P.getCurrentTime)?P.getCurrentTime():0,(window.P&&P.getDuration)?P.getDuration():0]")
                if s[1] or s[2]>1.5: break
            r["embed"]=s
            if r in res[:4]:
                pg.wait_for_timeout(80000); print("LONG",r["t"],pg.evaluate("[S,E,P.getCurrentTime()]"))
            if r is res[0]: pg.screenshot(path="/tmp/first.png")
        except Exception as e: r["embed"]=[-8,str(e)[:60],0,0]
        pg.close()
    # one song to the end of a minute and further
    b.close()
for r in res: print(f'{r["t"][:28]:28} {r["a"][:20]:20} {r["s"]:4} -> {r["n"][:30]:30} {r["u"][:18]:18} {r["d"]:4} sure={r["sure"]} first={r["first"]} {r["ly"]:15} {r["lt"]}s embed={r["embed"]}')
n=len(res);print("TOTAL",n,"sure",sum(r["sure"] for r in res),"firstok",sum(r["first"] for r in res),"synced",sum(r["ly"].startswith("synced") for r in res),"played",sum(r["embed"][2]>1.5 for r in res),"err",collections.Counter(str(r["embed"][1]) for r in res),"search ms",sorted(r["ms"] for r in res)[n//2],"lyrics s",sorted(r["lt"] for r in res)[n//2])

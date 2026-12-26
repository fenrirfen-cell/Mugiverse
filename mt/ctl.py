import json,re,unicodedata,collections,urllib.request,urllib.parse,time
norm=lambda x:re.sub(r"[^\w]+"," ",unicodedata.normalize("NFKD",re.sub(r"[\(\[].*|feat\..*","",x)).lower()).split()
rows=collections.OrderedDict()
for l in open("/tmp/sc.tsv").read().split("\n"):
    if l:
        f=l.split("\t"); rows.setdefault((f[0],f[1],int(f[2])),[]).append(f[4:])
def oe(u):
    try:
        return json.load(urllib.request.urlopen("https://soundcloud.com/oembed?format=json&url="+urllib.parse.quote(u),timeout=20)).get("title","")[:40]
    except Exception as e: return "ERR "+str(e)[:40]
def hyd(u):
    try:
        t=urllib.request.urlopen(urllib.request.Request(u,headers={"User-Agent":"Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/143.0 Safari/537.36"}),timeout=20).read().decode()
        d=[h["data"] for h in json.loads(re.search(r"window\.__sc_hydration = (\[.*?\]);</script>",t).group(1)) if h["hydratable"]=="sound"][0]
        return d["policy"],d["monetization_model"],d["embeddable_by"],round(d["duration"]/1000),round(d["full_duration"]/1000),d.get("user",{}).get("username")
    except Exception as e: return ("ERR",str(e)[:50],"",0,0,"")
pol=collections.Counter(); offi=0; full=0; anyfull=0
for k,c in rows.items():
    t,a,s=k
    off=[x for x in c if set(norm(a))&set(norm(x[2])) and set(norm(t))&set(norm(x[1]))]
    pick=(off or [None])[0]
    others=[x for x in c if x is not pick and abs(int(x[3])-s)<=6 and set(norm(t))&set(norm(x[1]))]
    h=hyd(pick[0]) if pick else None; time.sleep(.6)
    if pick: offi+=1; pol[h[0]]+=1; full+= h[0]!="ERR" and h[0]!="SNIP" and h[0]!="BLOCK"
    if others: anyfull+=1
    print("CTL",t[:24],"|",a[:16],s,"| artist's own:",pick and (pick[1][:26],pick[2][:16],pick[3]),h,"| someone else's:",len(others),others and others[0][2][:18])
print("CTL TOTAL",len(rows),"artist upload",offi,"plays in full",full,"policies",dict(pol),"copies by others",anyfull)

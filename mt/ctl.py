from playwright.sync_api import sync_playwright
import re
H=re.search(r'HTML="""(.*?)"""',open('mt/check.py').read(),re.S).group(1)
V=[("zoo (plain video)","jNQXAC9IVRw"),("YouTube's own demo","M7lc1UVf-VE"),("Rick Astley video","dQw4w9WgXcQ"),("Big Buck Bunny","aqz-KE-bpKQ"),("Adele Hello video","YQHsXMglC9A"),("Billie bad guy video","DyDfgMOUjCI"),("Queen video","fJ9rUzIMcZQ"),("Despacito video","kJQP7kiw5Fk"),("Linkin Park Numb video","kXYiU_JCYtU"),("Weeknd video","4NRXx7tOVk8"),("Topic song Hello","SONG")]
import json
res=json.load(open('/tmp/res.json')); song=[r for r in res if r["t"]=="Hello"][0]["id"]
with sync_playwright() as p:
    b=p.chromium.launch(channel="chrome",args=["--autoplay-policy=no-user-gesture-required"])
    for host in ("https://com.fenrirread.app","https://mugi.example"):
        for n,v in V+[("Topic "+r["t"],r["id"]) for r in res[1:4]]:
            v=song if v=="SONG" else v; body=H%v; g=b.new_page(); g.route(host+"/**",lambda q:q.fulfill(body=body,content_type="text/html")); g.goto(host+"/")
            for _ in range(24):
                g.wait_for_timeout(500); s=g.evaluate("[S,E,(window.P&&P.getCurrentTime)?P.getCurrentTime():0]")
                if s[1] or s[2]>2: break
            t=""
            for f in g.frames[1:]:
                try: t+=re.sub(r"\s+"," ",f.evaluate("document.body.innerText"))[:140]
                except Exception: pass
            print("CTL",host[8:],n,v,s,"|",t); g.close()
    for u in ("https://music.youtube.com/watch?v="+song,"https://m.youtube.com/watch?v="+song,"https://www.youtube.com/watch?v=jNQXAC9IVRw"):
        g=b.new_page(); 
        try:
            g.goto(u,timeout=40000); g.wait_for_timeout(12000)
            print("CTL page",u,g.evaluate("(()=>{let v=document.querySelector('video');return [location.href.slice(0,80),v&&v.currentTime,v&&v.paused,document.body.innerText.replace(/\\s+/g,' ').slice(0,220)]})()"))
        except Exception as e: print("CTL page",u,str(e)[:100])
        g.close()
    b.close()

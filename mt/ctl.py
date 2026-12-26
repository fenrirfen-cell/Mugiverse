import json,urllib.request,urllib.parse,urllib.error,collections,time
def o(v):
    try: urllib.request.urlopen("https://www.youtube.com/oembed?format=json&url="+urllib.parse.quote("https://www.youtube.com/watch?v="+v),timeout=20).read(); return "yes"
    except urllib.error.HTTPError as e: return "no%d"%e.code
    except Exception as e: return str(e)[:30]
def e(v):
    import re
    try:
        t=urllib.request.urlopen(urllib.request.Request("https://www.youtube.com/embed/"+v,headers={"Referer":"https://com.fenrirread.app/","User-Agent":"Mozilla/5.0 (Linux; Android 14; SM-S918B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0 Mobile Safari/537.36","Accept-Language":"en-US"}),timeout=20).read().decode()
        m=re.search(r'\\?"playabilityStatus\\?":\{\\?"status\\?":\\?"(\w+)',t) or re.search(r'previewPlayabilityStatus.{0,40}?status\\?":\\?"(\w+)',t); r=re.search(r'reason\\?":\\?"([^"\\]+)',t); return (m and m.group(1),r and r.group(1))
    except Exception as x: return str(x)[:40]
for n,v in [("zoo","jNQXAC9IVRw"),("demo","M7lc1UVf-VE"),("Rick","dQw4w9WgXcQ"),("Hello video","YQHsXMglC9A"),("bad guy video","DyDfgMOUjCI"),("Queen video","fJ9rUzIMcZQ"),("Weeknd video","4NRXx7tOVk8"),("not a real one","aaaaaaaaaaa")]: print("CTL",n,o(v),e(v))
R=json.load(open('/tmp/res.json')); a=[]; b=[]
for r in R: x=o(r["id"]); a.append(x); y=str(e(r["id"])); b.append(y); time.sleep(.3)
print("CTL songs oembed",collections.Counter(a)); print("CTL songs embed page",collections.Counter(b))

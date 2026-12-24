import json,sys
from playwright.sync_api import sync_playwright
D='composeApp/src/commonMain/kotlin/com/nuvio/app/features/shorts/'
k=open(D+'ShortsSpeed.kt').read(); js=k[k.index('SCRIPT = """')+12:]; js=js[:js.index('"""')].replace('@DOOR@','mugiX')
door="(()=>{const L=[];window.said=L;window.mugiX={postMessage:m=>{L.push(m)},onmessage:null}})();"
INFO="""()=>{const out=[];const all=(r,o)=>{r.querySelectorAll('*').forEach(e=>{if(e.tagName==='VIDEO')o.push(e);if(e.shadowRoot)all(e.shadowRoot,o)});return o};
const b=e=>{const r=e.getBoundingClientRect();return [r.left,r.top,r.width,r.height].map(Math.round).join(',')};
for(const v of all(document,[])){const ch=[];let e=v,n=0;while(e&&n++<16){const s=getComputedStyle(e);ch.push(e.tagName+'.'+String(e.className).slice(0,70)+' ['+b(e)+'] '+s.position+' z'+s.zIndex+(s.transform!=='none'?' T':'')+(s.contain!=='none'?' contain:'+s.contain:'')+(s.overflow!=='visible'?' o:'+s.overflow:'')+(s.maxHeight!=='none'?' mh:'+s.maxHeight:'')+(s.backdropFilter&&s.backdropFilter!=='none'?' BF':'')+(s.animationName!=='none'?' anim:'+s.animationName:'')+(s.contentVisibility&&s.contentVisibility!=='visible'?' cv':''));e=e.parentElement||(e.getRootNode().host)}
out.push({dur:v.duration,paused:v.paused,ready:v.readyState,src:(v.currentSrc||'').slice(0,60),err:v.error&&v.error.message,ch})}
return {url:location.href.slice(0,90),said:window.said&&said.slice(-14),out,iw:innerWidth,ih:innerHeight}}"""
def show(q,t):
    print('=====',t)
    for f in q.frames:
        try:
            i=f.evaluate(INFO)
            if i['out'] or f==q.main_frame: print(json.dumps(i,indent=0))
        except Exception as e: print('frame err',f.url[:80],str(e)[:100])
with sync_playwright() as p:
    b=p.chromium.launch(channel='chrome',args=['--autoplay-policy=no-user-gesture-required']); c=b.new_context(viewport={'width':416,'height':572},has_touch=True,is_mobile=True,device_scale_factor=2,user_agent="Mozilla/5.0 (Linux; Android 16; SM-F966U Build/BP2A; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/143.0.0.0 Mobile Safari/537.36",locale='en-US'); c.add_init_script(door+js)
    q=c.new_page(); c.on('page',lambda w: w!=q and print('POPUP',w.url[:60])) ; q.goto('https://dramaexpress.net/series/let-me-go-brother/episode-1',timeout=60000)
    import base64
    def shot(n):
        b64=base64.b64encode(q.screenshot(type='jpeg',quality=35,scale='css')).decode(); print('IMG',n,b64)
    try: q.get_by_role('button',name='Play',exact=True).first.wait_for(timeout=25000)
    except Exception as e: print('no play',str(e)[:100])
    print(q.evaluate("document.body.innerText.slice(0,400)")); shot('a')
    for t in range(3):
        try: q.get_by_role('button',name='Play',exact=True).first.tap(timeout=4000)
        except Exception as e: print('tap',str(e)[:160])
        q.wait_for_timeout(5000); q.bring_to_front()
        if any(f.evaluate("!!document.querySelector('video')") for f in q.frames if not f.is_detached()): break
    q.wait_for_timeout(6000); show(q,'playing'); shot('b')
    def ask(m):
        for f in q.frames:
            try: f.evaluate("m=>window.mugiX&&mugiX.onmessage&&mugiX.onmessage({data:m})",m)
            except Exception as e: print('x',str(e)[:80])
    ask('full:1'); q.wait_for_timeout(3000); show(q,'asked full'); shot('c'); q.wait_for_timeout(3000); shot('d')
    ask('full:0'); q.wait_for_timeout(1500); show(q,'asked small'); shot('e')

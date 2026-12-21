// All coordinates refer to the supplied PDF boards at the reference widths below.
// Only artwork uses image regions. UI, text and gestures are implemented separately.
const boards = {
  0:[850,777,{logo:[77,82,39,34],winter:[97,208,280,123],drum:[76,422,114,56],
    dune:[75,518,98,107],fire:[183,518,93,107],sky:[285,518,91,107],
    camp:[485,182,48,69],tent:[611,179,162,54]}],
  2:[850,567,{spring:[470,151,70,95],north:[548,151,69,95],dragon:[625,151,69,95],
    heaven:[471,304,69,90],city:[548,304,69,90],sun:[626,304,68,90]}],
  11:[850,567,Object.fromEntries(Array.from({length:9},(_,i)=>['b'+i,[[320,396,473][i%3],[110,214,314][Math.floor(i/3)],62,59]]))],
  9:[560,373,{silver:[26,59,151,77],manga:[48,206,43,62],novel:[114,206,42,62]}]
}
function art(key,cls=''){
  for(const [board,[w,h,rects]] of Object.entries(boards)){
    if(!rects[key])continue
    const [x,y,a,b]=rects[key]
    return '<span class="art '+cls+'" style="background-image:var(--art'+board+');background-size:'+100*w/a+'% '+100*h/b+'%;background-position:'+100*x/(w-a)+'% '+100*y/(h-b)+'%"></span>'
  }
}
const paths={
 home:'M3 10L12 3L21 10V21H15V14H9V21H3Z',
 search:'M17 10A7 7 0 1 1 3 10A7 7 0 1 1 17 10M15 15L22 22',
 list:'M5 3H19V22L12 17L5 22Z',
 user:'M17 7A5 5 0 1 1 7 7A5 5 0 1 1 17 7M3 21Q3 14 12 14T21 21Z',
 book:'M12 6Q7 2 2 5V20Q7 17 12 21Q17 17 22 20V5Q17 2 12 6V21',
 film:'M2 4H22V20H2ZM6 4V20M18 4V20M2 9H6M18 9H22M2 15H6M18 15H22M6 12H18',
 gift:'M2 8H22V12H2ZM4 12V22H20V12M12 8V22M12 8Q2 7 6 3Q10 0 12 8Q14 0 18 3Q22 7 12 8',
 bell:'M3 18H21Q18 15 18 10A6 6 0 0 0 6 10Q6 15 3 18ZM10 21Q12 23 14 21M12 2V4',
 calendar:'M3 5H21V21H3ZM3 10H21M8 3V7M16 3V7M8 15H10M14 15H16',
 layers:'M2 8L12 2L22 8L12 14ZM2 12L12 18L22 12M2 16L12 22L22 16',
 sliders:'M2 6H7M10 6H22M2 12H14M17 12H22M2 18H6M9 18H22M7 4H10V8H7ZM14 10H17V14H14ZM6 16H9V20H6Z',
 play:'M6 3L20 12L6 21Z',grid:'M3 3H10V10H3ZM14 3H21V10H14ZM3 14H10V21H3ZM14 14H21V21H14Z',
 clock:'M22 12A10 10 0 1 1 2 12A10 10 0 1 1 22 12M12 6V12L16 15',
 compass:'M12 1L14.4 9.6L23 12L14.4 14.4L12 23L9.6 14.4L1 12L9.6 9.6Z',
 sort:'M2 6H22M5 12H19M9 18H15',back:'M21 12H3L11 4M3 12L11 20',
 lock:'M4 10H20V22H4ZM7 10V7A5 5 0 0 1 17 7V10M12 15V18',
 more:'M12 4h.1M12 12h.1M12 20h.1',download:'M12 2V16L6 10M12 16L18 10M3 20H21'
}
const icon=k=>'<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="'+(k==='more'?3.5:1.55)+'" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="'+paths[k]+'"/></svg>'
const btn=(a,t,c='',label='')=>'<button data-a="'+a+'" class="'+c+'" '+(label?'aria-label="'+label+'"':'')+'>'+t+'</button>'
const tool=(a,k,label=a)=>btn(a,icon(k),'',label)
const bar=n=>'<span class="bar"><i style="width:'+n+'%"></i></span>'
const sub=t=>'<small class="sub">'+t+'</small>'
const row=(a,k,t,d='',end='›',c='')=>btn(a,(paths[k]?icon(k):k)+'<div><b>'+t+'</b>'+sub(d)+'</div><span class="link">'+end+'</span>','row '+c)
const heading=(t,a='')=>'<div class="heading"><h2>'+t+'</h2>'+(a?btn(a,'See all'):'')+'</div>'
const rail=(...items)=>'<div class="rail">'+items.join('')+'</div>'
const tabs=(items,value,key)=>'<div class="tabs">'+items.map(v=>btn(key+':'+v,v,v===value?'active':'')).join('')+'</div>'
const head=t=>'<div class="head">'+tool('back','back','Back')+'<h2>'+t+'</h2></div>'
const types=['Movies','TV Shows','Anime','Asian Drama'], filters=['All',...types]
const films=[
 ['The Long Winter','winter',0],['Drummer Boy','drum',1],['Dune: Part Two','dune',0],['Ember Road','fire',0],
 ['Your Name','sky',2],['The Spring Letter','spring',3],['Northern Lights','north',0],['The Last Dragon','dragon',2],
 ['Sky Sanctuary','heaven',2],['City of Echoes','city',3],['The Golden Plains','sun',0],['Silver Horizon','silver',2]
].map(([title,img,type],id)=>({title,img,type:types[type],id}))
const books=['The Stellaris Chronicles','Moonlit Apprentice','Frostleaf Guardian','Verdant Remnants','Crimson Covenant','Clockwork Paradox','Azure Leviathan','Petalstone Chronicles','Celestial Archive','Silver Horizon','Silver Horizon: Beyond','Peaceful Camping Life'].map((title,id)=>({title,id,img:['manga','novel','camp'][id-9]||'b'+id,category:id<9?'Webtoon':id===10?'Light Novel':'Manga',progress:[46,0,61,0,50,12,0,31,20,8,0,52][id]}))
const prefs={
 'Account & Profiles':['Account','Switch Profile'],
 'Appearance & Layout':['Appearance','Layout','Appearance & Motion','Settings'],
 'Privacy & Safety':['Profiles & PINs','Privacy'],
 'Sources & Extensions':['Sources','Content & Discovery'],
 'Playback & Reading':['Player interface','Audio','Subtitles','Video','Buffer and cache','P2P streaming'],
 'Library & Tracking':['Trackers','Library Source','Watch Progress','Reading backups'],
 Notifications:['Release alerts','Now streaming alerts'],
 'Advanced Settings':['Remember Last Profile','Sentry Crash Reports','Clear Continue Watching Cache'],
 'About MugiVerse':['MugiVerse credits','Version & updates']
}
const groups=['Personal','Media','General']
const descriptions=['Profiles, accounts and sync','Themes, navigation and motion','Profiles, PINs, locks and privacy','Manage providers','Player and reader preferences','Auto-sort, progress and trackers','Alerts and reminders','Storage, data and troubleshooting','Version, credits and updates']
const switches={'Remember Last Profile':true,'Sentry Crash Reports':false,'Release alerts':true,'Now streaming alerts':false,'Rediscover shelf on Home':true,'Media DNA in Captain’s Log':true,'Source Catalogue':true,Stremio:false}
const destinations=['Cinema','Library','Sources','Calendar','Title page','Surprise Me','My List','Smart Shelves','Secret Library','Profile','Trackers','Settings']
document.querySelector('#mark').innerHTML=art('logo')
document.querySelector('nav').innerHTML=destinations.map(v=>btn(v,v)).join('')

// Each preview has its own in-memory state and two independent navigation stacks.
function preview(initial){
 const el=document.createElement('article')
 document.querySelector('main').append(el)
 const $=s=>el.querySelector(s)
 let mode=initial, stack={Cinema:[{name:'Cinema'}],Library:[{name:'Library'}]}
 const current=()=>stack[mode].at(-1)
 let secret=false,hidden=new Set([8]),selection=null,drag=null,hold,timer,matchTimer
 let source='',catalog='AniList',category='Movies',compact=false,following=new Set([11]),saved=new Set([2,4,5,1])
 let library=[{cat:'Webtoon',sort:'Recent'},{cat:'All Books',sort:'Recent'}]
 const lib=()=>library[+secret]
 const settings={...switches},shelves=['New chapters since last read','Expected soon','Almost finished','Ready offline','Untouched for 30 days','Continue the story','Based on something you watched']
 let start='Last used',wheelIndex=0
 function remember(){current().y=$('.scroll')?.scrollTop||0}
 function go(name,opts={}){
   remember()
   stack[mode].push({name,...opts})
   render()
 }
 function change(m){remember();mode=m;render()}
 function root(m){remember();mode=m;stack[m]=[{name:m}];render()}
 function libraryBooks(){
   const {cat,sort}=lib()
   const items=books.filter(b=>hidden.has(b.id)===secret&&(cat==='All Books'||cat===b.category))
   if(sort==='Title')items.sort((a,b)=>a.title.localeCompare(b.title))
   if(sort==='Progress')items.sort((a,b)=>b.progress-a.progress)
   return items
 }
 function showGrid(items,isBook=false,list=false,meta=false){
   return '<div class="grid '+(list?'list':'')+'">'+items.map(o=>btn((isBook?'book':'film')+':'+o.id,art(o.img)+'<div><span class="caption">'+o.title+'</span>'+(meta?sub('★ '+(7+o.id%3)+'.2 · '+o.id*6+'%'):'')+(isBook||meta?bar(isBook?o.progress:o.id*6):'')+'</div>',selection===o.id&&isBook?'chosen':'')).join('')+'</div>'+(items.length?'':sub('No titles in this category.'))
 }
 const shelf=ids=>showGrid(ids.map(i=>films[i]))
 function cinema(){
   const special=category==='Anime'||category==='Asian Drama'
   const hero=films[category==='Anime'?11:category==='Asian Drama'?5:category==='TV Shows'?1:0]
   return '<header>'+btn('Sources',art('logo','logo'),'','Sources')+'<b></b>'+tool('Log','book')+tool('Surprise Me','gift')+tool('Alerts','bell')+'</header>'+
    (source?heading(source):tabs(types,category,'category')+rail(toolText('Calendar','calendar'),special?btn('Airing',category==='Anime'?'Airing':'Airing now'):toolText('Catalogs','layers'),special?btn('region',current().region||(category==='Anime'?'Both':'K-Drama')):'',tool('Browse feed','sliders'))+
    '<div class="hero">'+art(hero.img)+'<b>Spotlight</b><div><h1>'+hero.title+'</h1><div class="flex">'+sub(hero.id?category:'2024　•　Drama / Adventure　•　2h 17m')+btn('film:'+hero.id,icon('play')+' Details','pill')+'</div></div></div>')+
    heading('Continue Watching','Log')+btn('film:1',art('drum')+'<div><b>Drummer Boy</b>'+sub('S1 E4 · A New Cadence')+bar(63)+'</div><span class="link">'+icon('play')+'</span>','resume flex')+
    (source.startsWith('Anime source')?'<center><br><br>'+sub('No shelves returned by this source.')+'<br>'+btn('retry','Try again','link')+'　'+btn('Home','Back to Home','link')+'</center>':
    heading(source?'Popular on AniChan':'Featured '+category)+shelf(source||category==='Anime'?[11,4,7]:category==='Asian Drama'?[5,9]:category==='TV Shows'?[1]:[2,3,4])+
    heading('For You','Catalogs')+sub('Because you watched '+hero.title)+shelf([5,6,7])+(settings['Rediscover shelf on Home']?heading('Rediscover','Catalogs')+shelf([8,9,10,11,0,1]):''))
 }
 function toolText(a,k){return btn(a,icon(k)+' '+a)}
 function libraryHome(){
   const {cat}=lib(),items=libraryBooks()
   wheelIndex=Math.min(wheelIndex,Math.max(0,items.length-1))
   return '<header><h1>'+(secret?'Secret Library':'Library')+'</h1>'+tool('Search','search')+(!secret?tool('Surprise','gift')+tool('Alerts','bell'):'')+tool('More','more')+'</header>'+
   (secret?'':rail(toolText('Browse','grid'),btn('Updates',icon('bell')+' Updates <b class="link">12</b>'),toolText('History','clock'))+
   (hidden.has(11)?'':'<div class="reader">'+art('tent')+'Continue Reading'+btn('Browse','Sources ﹀','corner')+'<div class="flex">'+art('camp')+'<div><b>Peaceful<br>Camping Life</b>'+sub('Ch. 119 · Web Central')+bar(52)+'</div>'+btn('book:11','▷ Resume','pill')+'</div></div>')+
   rail(...['Rediscover','New','Offline','For You','More'].map(t=>btn(t==='More'?'Smart Shelves':t,t))))+
   '<div class="tabs">'+['Manga','Webtoon','Light Novel','All Books'].map(t=>btn('cat:'+t,t+(cat===t?' '+items.length:''),cat===t?'active':'')).join('')+tool('Sort','sort')+'</div>'+showGrid(items,true)
 }
 function dock(){
   const libMode=mode==='Library',page=current().name
   return '<div class="dock '+(compact||page==='Profile'?'compact':'')+'">'+btn(libMode?'Cinema':'Library',icon(libMode?'film':'book')+'<span>'+(libMode?'Watch':'Library')+'</span>','switch')+
   (libMode?'<div class="island wheel"><div class="grip" role="slider" tabindex="0" aria-label="Jump to book" aria-valuemin="1" aria-valuemax="'+Math.max(1,libraryBooks().length)+'" aria-valuenow="'+(wheelIndex+1)+'"><i></i><i></i><i></i></div>'+btn('prev','−','','Previous book')+tool('hold','compass','Hold to toggle Secret Library')+btn('next','+','','Next book')+'</div>':
   '<div class="island">'+['Home','Search','My List','Profile'].map((a,i)=>btn(a,icon(['home','search','list','user'][i])+'<span>'+a+'</span>',page===(i?a:'Cinema')?'active':'')).join('')+'</div>')+'</div>'
 }
 function profile(){
   return '<header><h1>Settings</h1>'+tool('Settings search','search')+'</header>'+row('Switch Profile','<span class="badge" style="background:#4a9034;border-radius:50%">J</span>','jose','Your profile','⇄ Switch','box')+row('Log','book','Captain’s Log','Streaks, stats & bounties','›','box')+
   Object.keys(prefs).map((t,i)=>(i%3?'':'<h3>'+groups[i/3].toUpperCase()+'</h3>')+row(t,['user','compass','lock','layers','play','book','bell','sliders','grid'][i],t,descriptions[i])).join('')
 }
 function toggle(t,d=''){return row('toggle:'+t,'',t,d,'<div class="toggle '+(settings[t]?'on':'')+'"></div>')}
 function trackers(){
   const group=(t,names)=>heading(t)+names.map((n,i)=>row('status','<span class="badge" style="background:'+['#b31332','#1268a8','#3355b2','#4c596e','#083bad'][i%5]+'">'+n.slice(0,2)+'</span>',n,['AniList','MyAnimeList'].includes(n)?'Anime & manga':['Komga','Kavita','Suwayomi'].includes(n)?'Two-way':'',n==='AniList'?'Connected · Jose':n==='Trakt'?'Unavailable':'Sign in')).join('')
   return head('Trackers')+group('Watching',['Trakt','AniList','MyAnimeList','Simkl','MDBList'])+group('Manga & comics',['Kitsu','MangaUpdates'])+group('Novels',['NovelUpdates'])+row('expand','', 'More trackers','',current().expand?'⌃':'⌄')+(current().expand?group('Manga & comics',['MangaBaka'])+group('Novels',['NovelList','RanobeDB'])+group('Regional',['Shikimori','Hikka','Bangumi'])+group('Self-hosted',['Komga','Kavita','Suwayomi']):'')+row('Library Source','layers','Library Source','','Nuvio Library ›')+row('Watch Progress','clock','Watch Progress','','Nuvio Sync ›')
 }
 function titlePage(f){
   const related=books.slice(9,11).filter(b=>!hidden.has(b.id))
   return head(f.title)+'<div class="hero">'+art(f.img)+'<span></span><div><h1>'+f.title+'</h1>'+sub(f.type)+'</div></div><br><div class="flex">'+btn('Installed sources','▷ Play','pill')+btn('follow',following.has(f.id)?'✓ Following':'+ Follow','pill')+btn('Characters','Characters','pill')+tool('save','list',saved.has(f.id)?'Remove from My List':'Save')+'</div>'+
   (f.id===11&&related.length?heading('Read the story')+'<div class="grid">'+related.map(b=>btn('match:'+b.id,art(b.img)+b.title+sub(b.id===9?'Original · Manga':'Sequel · Light novel'))).join('')+'</div>':'')+
   heading('Synopsis')+sub(f.id===11?'A young traveler seeks the fabled Silver Horizon, a secret said to rewrite the world.':'A journey across an unfamiliar landscape changes everything.')+row('Installed sources','layers','Installed sources')
 }
 function content(p){
   const n=p.name,filter=p.filter||'All'
   const filtered=films.filter(f=>filter==='All'||filter===f.type)
   if(n in prefs)return head(n)+prefs[n].map(t=>t in settings?toggle(t):row(t,'',t)).join('')
   switch(n){
    case 'Cinema':return cinema()
    case 'Library':return libraryHome()
    case 'Profile':return profile()
    case 'Trackers':return trackers()
    case 'Settings':return head(n)+heading('Open on start')+tabs(['Last used','Cinema','Library'],start,'start')+'<br>'+sub('Library opens behind its lock. Secret Library never opens on its own.')+row('Streaming services','','Streaming services','US · All services')+toggle('Now streaming alerts','Alert me when a title in My List starts streaming on my services.')+toggle('Rediscover shelf on Home','Unfinished, saved-but-not-started and new-season picks from your history.')+toggle('Media DNA in Captain’s Log','Your local taste profile (never leaves this phone).')
    case 'Content & Discovery':return head(n)+heading('Anime metadata')+row('Trackers','layers','AniList','Browse and your list')+row('Trackers','layers','MyAnimeList','Sign in through Trackers to sync your lists')+heading('Movie & TV metadata')+row('status','film','TMDB','Full artwork, genres and filters')+row('Trackers','film','Simkl','Public catalogue, no sign-in needed')+toggle('Source Catalogue','Show installed source lists in Home')+toggle('Stremio','Browse with your installed addons')
    case 'Title page':return titlePage(films[p.id??11])
    case 'Book':{
      const b=books[p.id]
      return head(b.title)+'<div style="width:48%;margin:5cqw auto">'+art(b.img).replace('style="','style="aspect-ratio:3/4;border-radius:14px;')+'</div>'+heading(b.title)+sub(b.category+' · '+b.progress+'% read')+bar(b.progress)+'<br>'+btn('Read','▷ Resume','pill')+(!hidden.has(b.id)&&[9,10].includes(b.id)?row('anime','film','Has an anime','Silver Horizon'):'')
    }
    case 'Find book':return head(n)+row('status','book',books[p.id].title,books[p.id].category)+heading(p.ready?'✓ Match ready':'Checking pinned sources…')+(p.ready?btn('book:'+p.id,'Open book','pill'):'')
    case 'My List':case 'Surprise Me':case 'Calendar':{
      const list=n==='My List',cal=n==='Calendar',choices=list?['Saved','Cloud']:cal?['Upcoming','Following']:['My List','Discover']
      const tab=p.tab||choices[0],items=filtered.filter(f=>tab==='Following'?following.has(f.id):tab==='Saved'||tab==='My List'?saved.has(f.id):tab!=='Cloud')
      const top=head(n)+tabs(choices,tab,'tab')+tabs(filters,filter,'filter')
      if(cal)return top+heading(tab==='Following'?'Release Radar':'Upcoming releases')+(items.map(f=>row('film:'+f.id,'calendar',f.title,f.type,'Dec '+(15+f.id))).join('')||sub('No releases in '+filter+'.'))
      if(list)return top+'<div class="flex" style="margin:4cqw 0">'+items.length+' saved '+tool('Search','search')+tool('view',p.view?'grid':'sort')+tool('Offline titles','download')+btn('reverse',p.reverse?'Oldest first ↑':'Recently added ↓')+'</div>'+showGrid(p.reverse?items:items.reverse(),false,p.view,true)
      return top+tabs(['Any','15 min','30 min','60 min'],p.time||'Any','time')+'<br><div class="hero">'+art('north')+'<span></span><center>'+icon('gift')+'</center><span></span></div><br><center>'+(items.length?btn('film:'+items[Math.floor(Math.random()*items.length)].id,'Surprise me','pill'):sub('No titles in '+filter+'.'))+'</center>'
    }
    case 'Smart Shelves':return head(n)+shelves.map((t,i)=>!books.some(b=>!hidden.has(b.id)&&b.id%4===i%4)?'':'<div class="flex">'+heading(t)+btn('up:'+i,'↑ Move up','link')+'</div>'+showGrid(books.filter(b=>!hidden.has(b.id)&&b.id%4===i%4),true)).join('')
    case 'Search':case 'Settings search':return head(n)+'<input aria-label="Search" placeholder="Search…" type="search"><section>'+results('')+'</section>'
    case 'Browse':return head(n)+['Sources','Extensions','Migration','Local files','Trackers'].map(t=>row(t==='Sources'?'Reading sources':t,'layers',t)).join('')
    case 'Catalogs':case 'Log':case 'Airing':return head(n)+showGrid(n==='Log'?[films[1],films[11]]:films)
    default:return head(n)+(n==='For You'?sub('Because you read '+(books.find(b=>!hidden.has(b.id))?.title||'a recent book')):'')+showGrid(books.filter(b=>!hidden.has(b.id)).slice(n==='History'?6:0),true)
   }
 }
 function results(q){
   const test=t=>t.toLowerCase().includes(q.toLowerCase())
   if(current().name==='Settings search')return [...Object.keys(prefs),'Settings','Trackers','Content & Discovery'].filter(test).map(t=>row(t,'sliders',t)).join('')
   return mode==='Cinema'?showGrid(films.filter(f=>test(f.title))):showGrid(books.filter(b=>hidden.has(b.id)===secret&&test(b.title)),true)
 }
 function render(){
   clearTimeout(matchTimer)
   const p=current(),n=p.name
   compact=false;selection=null;drag=null
   el.className='phone'+(mode==='Library'&&secret?' secret':'')+([...'Profile|Settings|Trackers|Content & Discovery|Settings search'.split('|'),...Object.keys(prefs)].includes(n)?' settings':'')
   el.innerHTML='<div class="scroll">'+content(p)+'</div>'+((mode==='Cinema'&&['Cinema','Profile','My List','Search'].includes(n))||n==='Library'?dock():'')
   const sc=$('.scroll')
   let last=sc.scrollTop=p.y||0
   function update(){
     if(drag)return
     const y=sc.scrollTop
     if(Math.abs(y-last)>3||y<5){compact=y>10&&y>last;last=y}
     $('.dock')?.classList.toggle('compact',compact||n==='Profile')
     if(n!==mode)return
     if(y>sc.clientWidth*.44&&!$('.mini')){
       const mini=document.createElement('div')
       mini.className='mini rail'
       mini.innerHTML=n==='Cinema'?btn('top',source||category)+toolText('Catalogs','layers'):btn('top',lib().cat+' · '+libraryBooks().length)+tool('Sort','sort')
       el.append(mini)
     }else if(y<=sc.clientWidth*.44)$('.mini')?.remove()
   }
   sc.onscroll=update;update()
   if(n==='Find book'&&!p.ready)matchTimer=setTimeout(()=>{p.ready=true;render()},950)
   if(el===document.querySelector('.phone'))document.querySelectorAll('nav button').forEach(b=>b.classList.toggle('active',b.dataset.a===(secret&&n==='Library'?'Secret Library':n)))
 }
 function sheet(html){
   $('.sheet')?.remove()
   el.insertAdjacentHTML('beforeend','<div class="sheet"><section><div style="width:12%;height:4px;background:#adbdcb;margin:0 auto 4cqw;border-radius:5px"></div>'+html+'</section></div>')
 }
 function menu(a,items){sheet(heading(a)+items.map(t=>row(t,'',t)).join(''))}
 function toast(msg,action=''){
   $('.toast')?.remove();clearTimeout(timer)
   el.insertAdjacentHTML('beforeend','<div class="toast flex">'+msg+action+'</div>')
   timer=setTimeout(()=>$('.toast')?.remove(),4500)
 }
 let undoId,expanded=true
 function sourceMenu(){
   sheet(row('Home','home','Home','Default Cinema feed')+row('sourcesToggle','','Sources','',expanded?'⌃':'⌄')+(expanded?sub('Aniyomi')+row('source:Anime source · Aniyomi','film','Anime source','Browse anime sources',source.startsWith('Anime')?'✓':'')+sub('CloudStream')+row('source:AniChan · CloudStream','layers','AniChan','Watch anime and more',source.startsWith('AniChan')?'✓':''):'')+row('Browse from','layers','Browse from',catalog+' · AniList / MAL / TMDB / Simkl')+row('Trackers','compass','Trackers','1 connected'))
 }
 function jump(i){
   const items=libraryBooks()
   if(!items.length)return
   wheelIndex=Math.max(0,Math.min(i,items.length-1))
   const target=$('.grid').children[wheelIndex]
   target.scrollIntoView({block:'center',behavior:'instant'})
   target.classList.add('chosen')
   setTimeout(()=>target.classList.remove('chosen'),1300)
 }
 function act(a){
   const p=current(),[key,v]=a.split(/:(.*)/s)
   $('.sheet')?.remove()
   remember()
   if(a==='Search'&&mode==='Library'){go(a);return}
   if(a in prefs||['Trackers','Content & Discovery','Settings','Calendar','Surprise Me','Profile','My List','Search','Settings search','Browse','Log','Smart Shelves','Catalogs','Airing','Rediscover','For You','Offline','History','Updates','New','Title page'].includes(a)){
     if(p.name!==a)go(a)
     return
   }
   switch(key){
    case 'Cinema':case 'Library':change(a);break
    case 'Home':source='';root('Cinema');break
    case 'back':
      if(stack[mode].length>1)stack[mode].pop()
      if(p.from)mode=p.from
      render();break
    case 'top':$('.scroll').scrollTop=0;break
    case 'Sources':sourceMenu();break
    case 'sourcesToggle':expanded=!expanded;sourceMenu();break
    case 'source':source=v;root('Cinema');break
    case 'Browse from':sheet(heading(a)+['AniList','MAL','TMDB','Simkl'].map(t=>row('catalog:'+t,'layers',t,'',catalog===t?'✓':'')).join(''));break
    case 'catalog':catalog=v;sourceMenu();break
    case 'retry':toast('No shelves returned.');break
    case 'category':category=v;p.region='';p.y=0;render();break
    case 'region':sheet((category==='Anime'?['Both','Sub','Dub']:['K-Drama','C-Drama','J-Drama','Thai Drama','Taiwanese Drama']).map(t=>row('setRegion:'+t,'',t)).join(''));break
    case 'setRegion':p.region=v;render();break
    case 'cat':lib().cat=v;wheelIndex=0;p.y=0;render();break
    case 'Sort':sheet(heading('Sort')+['Recent','Title','Progress'].map(t=>row('sort:'+t,'',t,'',lib().sort===t?'✓':'')).join(''));break
    case 'sort':lib().sort=v;wheelIndex=0;render();break
    case 'More':menu('Library',secret?['Trackers']:['Smart Shelves','Trackers','Browse']);break
    case 'film':go('Title page',{id:+v});break
    case 'book':go('Book',{id:+v});break
    case 'match':mode='Library';secret=false;stack.Library.push({name:+v===9?'Book':'Find book',id:+v,from:'Cinema'});render();break
    case 'anime':mode='Cinema';stack.Cinema.push({name:'Title page',id:11,from:'Library'});render();break
    case 'follow':case 'save':{
      const set=a==='follow'?following:saved,id=p.id??11
      set.has(id)?set.delete(id):set.add(id);render()
      if(a==='save')toast(saved.has(id)?'Saved to My List':'Removed from My List')
      break
    }
    case 'Alerts':menu('Alerts',mode==='Cinema'?['Notifications','Calendar']:['Notifications','Updates']);break
    case 'tab':case 'filter':case 'time':p[key]=v;render();break
    case 'view':case 'reverse':case 'expand':p[a]=!p[a];render();break
    case 'toggle':settings[v]=!settings[v];render();break
    case 'start':start=v;render();break
    case 'up':if(+v)shelves.splice(v-1,0,shelves.splice(+v,1)[0]);render();break
    case 'Surprise':{
      const items=libraryBooks()
      if(items.length)go('Book',{id:items[Math.floor(Math.random()*items.length)].id})
      else toast('No books in this category.')
      break
    }
    case 'prev':case 'next':jump(wheelIndex+(a==='prev'?-1:1));break
    case 'hold':break
    case 'cancel':render();break
    case 'Private':undoId=selection;hidden.add(selection);render();toast('Moved to Secret Library',btn('Undo','Undo','link'));break
    case 'Undo':hidden.delete(undoId);render();break
    case 'Read':if(selection!==null)go('Book',{id:selection});else toast('Reader preview only');break
    case 'Installed sources':menu(a,['AniChan · CloudStream','Anime source · Aniyomi']);break
    case 'Characters':sheet(heading(a)+row('status','user','Main character','Lead')+row('status','user','Supporting character','Recurring'));break
    default:toast('Visual sample only · No live action')
   }
 }
 let suppressed=false,origin
 el.oninput=e=>{if(e.target.matches('input'))$('.scroll section').innerHTML=results(e.target.value)}
 el.oncontextmenu=e=>e.preventDefault()
 el.onclick=e=>{
   if(suppressed)return
   if(e.target.matches('.sheet'))e.target.remove()
   const b=e.target.closest('button')
   if(b)act(b.dataset.a)
 }
 el.onkeydown=e=>{
   suppressed=false
   if(e.target.matches('.grip')&&['ArrowLeft','ArrowRight'].includes(e.key))act(e.key==='ArrowLeft'?'prev':'next')
 }
 el.onpointerdown=e=>{
   clearTimeout(hold);suppressed=false
   const a=e.target.closest('button')?.dataset.a
   origin=[e.clientX,e.clientY]
   if(e.target.closest('.grip')&&libraryBooks().length){
     wheelIndex=Math.min(wheelIndex,libraryBooks().length-1)
     e.target.setPointerCapture(e.pointerId)
     drag={id:e.pointerId,start:wheelIndex,index:wheelIndex};suppressed=true
     moveWheel(0)
   }else if(a==='hold'||(a?.startsWith('book:')&&current().name==='Library'&&!secret)){
     hold=setTimeout(()=>{
       suppressed=true
       if(a==='hold'){
         remember();lib().y=current().y;secret=!secret;current().y=lib().y||0;wheelIndex=0;render()
       }else{
         selection=+a.split(':')[1]
         $('.chosen')?.classList.remove('chosen')
         e.target.closest('button').classList.add('chosen')
         $('.actions')?.remove()
         el.insertAdjacentHTML('beforeend','<div class="actions">'+['Move','Read','Private','Download','More','cancel'].map(v=>btn(v,v==='cancel'?'✕':v,v==='Private'?'link':'')).join('')+'</div>')
       }
     },540)
   }
 }
 function moveWheel(dx){
   const items=libraryBooks(),len=items.length
   const i=drag.index=Math.max(0,Math.min(len-1,drag.start+Math.round(dx/22)))
   $('.peek')?.remove()
   el.insertAdjacentHTML('beforeend','<div class="peek"><div>'+[-1,0,1].map(k=>art(items[(i+k+len)%len].img).replace('style="','style="transform:rotate('+(k*9+dx%22/5)+'deg);')).join('')+'</div>'+items[i].title+' · '+(i+1)+' / '+len+'</div>')
 }
 el.onpointermove=e=>{
   if(!origin)return
   const dx=e.clientX-origin[0]
   if(Math.hypot(dx,e.clientY-origin[1])>7)clearTimeout(hold)
   if(drag?.id===e.pointerId)moveWheel(dx)
 }
 el.onpointerup=el.onpointercancel=e=>{
   clearTimeout(hold);origin=null
   if(drag?.id!==e.pointerId)return
   const i=drag.index;drag=null;$('.peek')?.remove()
   if(e.type==='pointerup'){jump(i);$('.grip').setAttribute('aria-valuenow',i+1)}
 }
 render()
 return name=>{
   source='';secret=name==='Secret Library'
   stack={Cinema:[{name:'Cinema'}],Library:[{name:'Library'}]}
   const m=['Library','Smart Shelves','Secret Library'].includes(name)?'Library':'Cinema'
   root(m)
   if(![m,'Secret Library'].includes(name))act(name)
 }
}
const navigate=preview('Cinema')
preview('Library')
document.querySelector('nav').onclick=e=>{if(e.target.dataset.a)navigate(e.target.dataset.a)}

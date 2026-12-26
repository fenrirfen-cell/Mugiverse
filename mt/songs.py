import urllib.request,urllib.parse,json,time
S="""Blinding Lights|The Weeknd
Hello|Adele
Bohemian Rhapsody|Queen
HUMBLE.|Kendrick Lamar
bad guy|Billie Eilish
Despacito|Luis Fonsi
Dynamite|BTS
Idol|YOASOBI
Gurenge|LiSA
Unravel|TK from Ling Tosite Sigure
Blue Bird|Ikimono-gakari
We Are!|Hiroshi Kitadani
Pretender|Official HIGE DANdism
Take On Me|a-ha
Africa|Toto
Smells Like Teen Spirit|Nirvana
Lose Yourself|Eminem
God's Plan|Drake
Levitating|Dua Lipa
As It Was|Harry Styles
Cruel Summer|Taylor Swift
Espresso|Sabrina Carpenter
Birds of a Feather|Billie Eilish
Last Last|Burna Boy
Essence|Wizkid
Calm Down|Rema
Tití Me Preguntó|Bad Bunny
Gasolina|Daddy Yankee
Dakiti|Bad Bunny
One Dance|Drake
No Role Modelz|J. Cole
Redbone|Childish Gambino
Snooze|SZA
Kill Bill|SZA
Superstition|Stevie Wonder
September|Earth, Wind & Fire
Hotel California|Eagles
Wonderwall|Oasis
Mr. Brightside|The Killers
In the End|Linkin Park
Numb|Linkin Park
Clair de Lune|Claude Debussy
Weightless|Marconi Union
Nightcall|Kavinsky
Resonance|HOME
Lovely Day|Bill Withers
Ditto|NewJeans
Super Shy|NewJeans
Kick Back|Kenshi Yonezu
Specialz|King Gnu"""
o=[]
for l in S.split("\n"):
    t,a=l.split("|")
    for k in range(3):
        try:
            d=json.load(urllib.request.urlopen("https://itunes.apple.com/search?"+urllib.parse.urlencode(dict(term=f"{t} {a}",entity="song",limit=1)),timeout=20))["results"]
            if d: o.append(f'{d[0]["trackName"]}\t{d[0]["artistName"]}\t{d[0]["trackTimeMillis"]//1000}')
            break
        except Exception as e: time.sleep(4)
    time.sleep(1)
open("/tmp/songs.tsv","w").write("\n".join(o)); print("songs",len(o))

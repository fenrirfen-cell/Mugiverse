import json,urllib.request,urllib.parse
for l in open("/tmp/found.tsv").read().split("\n"):
    if l: print("CTL",l)
q=json.load(urllib.request.urlopen(urllib.request.Request("https://lrclib.net/api/search?"+urllib.parse.urlencode(dict(track_name="AIZO",artist_name="King Gnu")),headers={"User-Agent":"MugiVerse check"}),timeout=25))
for x in q[:6]: print("CTL lyrics",x["trackName"],x["artistName"],x["duration"],"timed",bool(x["syncedLyrics"]))

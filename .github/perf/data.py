"""A library with music in it, so that every version draws the same."""
import json, time, sys
import os; base = f"file:///data/data/{os.environ.get('P', 'app.bbmplay.tv')}/files/covers/"
def track(i): return dict(id=f"song{i:07d}", title=f"Song number {i}", artists=[dict(name=f"Singer {i % 9}", id=f"UC{i % 9}")], album=dict(name=f"Album {i % 12}"), art=f"{base}{i % 40}.jpg", seconds=200 + i)
tracks = [track(i) for i in range(80)]
saved = [dict(kind="Album", id=f"MPREb_{i}", title=f"Album {i}", subtitle=f"Album • Singer {i % 9}", art=f"{base}{i % 40}.jpg") for i in range(12)]
artists = [dict(kind="Artist", id=f"UC{i}", title=f"Singer {i}", art=f"{base}{i + 20}.jpg") for i in range(9)]
lists = [dict(id=f"list{i}", name=f"Playlist {i}", tracks=tracks[i * 5:i * 5 + 20], made=1) for i in range(8)]
s = dict(welcomed=True, updates=False, favouriteArtists=artists, look="Dark", region="US", language="en")
if len(sys.argv) > 2: s["look"] = sys.argv[2]
json.dump(dict(liked=tracks, saved=saved, recent=tracks[:20], playlists=lists, queue=tracks[:30], queueIndex=3, queueFrom="Liked songs", settings=s, playlistsTidied=True), open(sys.argv[1] + "/library.json", "w"))
now = int(time.time() * 1000)
with open(sys.argv[1] + "/plays.jsonl", "w") as f:
    for k in range(400): i = k % 20; f.write(json.dumps(dict(t=now - (400 - k) * 3_000_000, s=180, i=tracks[i]["id"], n=tracks[i]["title"], a=f"Singer {i % 9}", ai=f"UC{i % 9}", p=tracks[i]["art"], l=200)) + "\n")

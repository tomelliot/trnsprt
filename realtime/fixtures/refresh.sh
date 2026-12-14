#!/bin/sh
# Captures the fixtures and the OpenAPI spec again. Run at a busy time of day.
set -eu
cd "$(dirname "$0")"
API=https://v6.vbb.transport.rest
UA='abfahrt-dev/1.0 (personal departures app)'
Q='duration=60&results=400&remarks=true&suburban=true&subway=true&tram=true&bus=true&ferry=false&express=false&regional=false&language=de'
get() { curl -sS --compressed -A "$UA" "$API$1" -o "$2"; sleep 1; }
get /.well-known/service-desc /tmp/vbb-spec.json && python3 -m json.tool /tmp/vbb-spec.json > ../openapi/vbb-v6.json
for p in 900100003:alexanderplatz-busy 900056101:wittenbergplatz-cancelled 900130002:pankow-delayed 900120003:ostkreuz-platform-change 900017101:mehringdamm-remarks 900175001:wuhletal 900100030:memhardstr-empty; do
  get "/stops/${p%%:*}/departures?$Q" /tmp/vbb-dep.json
  python3 -c 'import json,sys; json.dump(json.load(open("/tmp/vbb-dep.json")), open(sys.argv[1], "w"), ensure_ascii=False, separators=(",", ":"))' "departures-${p#*:}.json"
done
get /stops/999999999/departures error-unknown-stop.json
python3 - "$API" "$UA" "$Q" <<'P'
import json, sys, time, urllib.request
api, ua, q = sys.argv[1:]
out = []
for i in "900003201 900007102 900009202 900013102 900017101 900023201 900029101 900038104 900052201 900056101 900062202 900078101 900100001 900100003 900100020 900100030 900110001 900110505 900120003 900120004 900130002 900140713 900160530 900175001 900180001 900193002".split():
    r = urllib.request.Request(f"{api}/stops/{i}/departures?{q}", headers={"User-Agent": ua})
    d = json.load(urllib.request.urlopen(r, timeout=20))
    out.append({"query": i, "updatedAt": d.get("realtimeDataUpdatedAt"), "departures": [[x["stop"].get("stationDHID") or x["stop"]["id"], x["line"]["name"], x["line"]["product"], x["direction"], (x.get("destination") or {}).get("name"), x["plannedWhen"]] for x in d["departures"]]})
    time.sleep(1)
json.dump(out, open("stop-id-mapping.json", "w"), ensure_ascii=False, separators=(",", ":"))
P

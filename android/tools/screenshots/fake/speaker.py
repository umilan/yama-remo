# Fake MusicCast speaker for screenshots: state comes from state.json next to this file (re-read per request)
import json, http.server, urllib.parse, os, sys
DIR = os.path.dirname(os.path.abspath(__file__))
def state():
    try: return json.load(open(os.path.join(DIR, "state.json")))
    except Exception: return {}
class H(http.server.BaseHTTPRequestHandler):
    def do_GET(s):
        st = state()
        if st.get("down"):
            s.connection.close(); return
        u = urllib.parse.urlparse(s.path); p = u.path.split("/v1/")[-1]
        if u.path == "/art.png":
            b = open(os.path.join(DIR, "art.png"), "rb").read()
            s.send_response(200); s.send_header("Content-Type", "image/png"); s.end_headers(); s.wfile.write(b); return
        if p == "main/getStatus":
            d = dict(response_code=0, power=st.get("power", "on"), volume=st.get("volume", 34), max_volume=100,
                     mute=st.get("mute", False), input=st.get("input", "airplay"))
        elif p == "netusb/getPlayInfo":
            d = dict(response_code=0, input=st.get("input", "airplay"), playback=st.get("playback", "play"),
                     artist=st.get("artist", ""), album=st.get("album", ""), track=st.get("track", ""),
                     albumart_url=st.get("art", ""), shuffle="off", repeat="off")
        elif p == "system/getFeatures":
            d = dict(response_code=0, system=dict(input_list=[dict(id=i) for i in
                     ["airplay", "aux", "optical", "bluetooth", "usb", "net_radio", "spotify", "server", "tidal"]]))
        elif p == "netusb/getPresetInfo":
            names = ["Radio FM", "Rádio Devín", "FIP", "BBC Radio 6 Music", "Radio Paradise", "KEXP 90.3"]
            d = dict(response_code=0, preset_info=[dict(input="net_radio", text=n) for n in names] +
                     [dict(input="unknown", text="") for _ in range(40 - len(names))])
        elif p == "system/getDeviceInfo":
            d = dict(response_code=0, model_name="NX-N500", device_id="00A0DEDEMO01")
        elif p == "system/getNetworkStatus":
            d = dict(response_code=0, network_name="Living room")
        else:
            d = dict(response_code=0)
        b = json.dumps(d).encode()
        s.send_response(200); s.send_header("Content-Type", "application/json"); s.end_headers(); s.wfile.write(b)
    def log_message(s, *a): pass
http.server.ThreadingHTTPServer(("127.0.0.1", 80), H).serve_forever()

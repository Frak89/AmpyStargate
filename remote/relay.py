"""Single-device, in-memory relay. Run behind a trusted HTTPS reverse proxy."""
import os, json, time, secrets, threading, hmac
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

class Relay:
    def __init__(self):
        self.lock=threading.Lock()
        self.session=None
        self.job=None
        self.presence=None
    def clean(self):
        now=time.monotonic()
        if self.presence and now-self.presence['seen']>75:self.presence=None
        if self.session and (now>self.session["until"] or now-self.session["seen"]>20):
            self.session=None
            self.job=None
        if self.job and now>self.job["until"]:
            self.job=None
    def call(self,role,path,data):
        with self.lock:
            self.clean()
            now=time.monotonic()
            if role=="device" and path in ("presence","presence_stop"):
                pid=data.get("presence_id")
                if not isinstance(pid,str) or not 1<=len(pid)<=80:raise ValueError("invalid presence")
                if path=="presence":
                    if self.presence and self.presence["id"]!=pid:raise ValueError("another device online")
                    self.presence={"id":pid,"seen":now}
                elif self.presence and self.presence["id"]==pid:self.presence=None
                return {"ok":True}
            if role=="operator" and path=="status" and not self.session and self.presence:
                return {"online":True,"control_authorized":False,"state":"standby"}
            if role=="device" and path=="start":
                if self.session: raise ValueError("session already active")
                pkg=data.get("package","")
                if not isinstance(pkg,str) or len(pkg)>200 or not pkg: raise ValueError("package required")
                self.session={"id":secrets.token_urlsafe(24),"package":pkg,"until":now+600,"seen":now}
                return {"session":self.session["id"]}
            if not self.session: raise ValueError("device offline")
            s=self.session
            if role=="device":
                if data.get("session")!=s["id"]: raise ValueError("wrong session")
                if path=="stop":
                    self.session=None;self.job=None
                    return {"ok":True}
                s["seen"]=now
                if path=="next":
                    if self.job and self.job["state"]=="queued":
                        self.job["state"]="delivered"
                        return {"job":{"id":self.job["id"],"command":self.job["command"]}}
                    return {"job":None}
                if path=="result":
                    j=self.job
                    if not j or j["state"]!="delivered" or j["id"]!=data.get("id"): raise ValueError("job expired")
                    j["state"]="done";j["result"]=data.get("result");j["until"]=now+90
                    return {"ok":True}
            if role=="operator":
                if path=="status": return {"online":True,"control_authorized":True,"package":s["package"],"seconds_left":int(s["until"]-now)}
                if path=="submit":
                    if self.job and self.job["state"]!="done": raise ValueError("another command pending")
                    if self.job: raise ValueError("retrieve previous result first")
                    command=data.get("command")
                    if not isinstance(command,dict) or command.get("action") not in ("screen","tap","swipe","back","status"): raise ValueError("invalid action")
                    if len(json.dumps(command))>1024: raise ValueError("command too long")
                    self.job={"id":secrets.token_urlsafe(16),"command":command,"state":"queued","until":now+45}
                    return {"id":self.job["id"]}
                if path=="result":
                    j=self.job
                    if not j or j["id"]!=data.get("id"): raise ValueError("job not available")
                    if j["state"]!="done": return {"state":j["state"]}
                    out={"state":"done","result":j["result"]};self.job=None
                    return out
            raise ValueError("unknown route")

def serve():
    keys={r:os.environ.get("AMPY_"+r.upper()+"_TOKEN","") for r in ("device","operator")}
    if any(len(v)<32 for v in keys.values()) or keys["device"]==keys["operator"]:
        raise SystemExit("Set two different random tokens, minimum 32 characters.")
    relay=Relay()
    class Handler(BaseHTTPRequestHandler):
        def log_message(self,*args): pass
        def do_POST(self):
            try:
                _,v,role,path=self.path.split("/")
                if v!="v1" or role not in keys: raise ValueError("route")
                if not hmac.compare_digest(self.headers.get("Authorization",""),"Bearer "+keys[role]):
                    self.send_json(401,{"error":"unauthorized"});return
                size=int(self.headers.get("Content-Length","0"))
                if not 0<size<=2_000_000: raise ValueError("body size")
                data=json.loads(self.rfile.read(size))
                if not isinstance(data,dict): raise ValueError("body")
                self.send_json(200,relay.call(role,path,data))
            except (ValueError,TypeError,KeyError) as e:
                self.send_json(400,{"error":str(e)})
        def send_json(self,status,payload):
            body=json.dumps(payload,separators=(",",":")).encode()
            self.send_response(status);self.send_header("Content-Type","application/json")
            self.send_header("Cache-Control","no-store");self.send_header("Content-Length",str(len(body)));self.end_headers();self.wfile.write(body)
    ThreadingHTTPServer(("127.0.0.1",int(os.environ.get("AMPY_PORT","8765"))),Handler).serve_forever()

if __name__=="__main__": serve()

"""Authorized operator CLI, or import call() from an agent tool."""
import os,sys,json,time,urllib.request
class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self,req,fp,code,msg,headers,newurl): return None
def call(path,data):
    endpoint=os.environ["AMPY_RELAY_URL"].rstrip("/")
    if not endpoint.startswith("https://"): raise ValueError("HTTPS required")
    req=urllib.request.Request(endpoint+"/v1/operator/"+path,json.dumps(data).encode(),{"Authorization":"Bearer "+os.environ["AMPY_OPERATOR_TOKEN"],"Content-Type":"application/json"})
    with urllib.request.build_opener(NoRedirect()).open(req,timeout=10) as r: return json.load(r)
def run(command):
    job=call("submit",{"command":command})["id"]
    until=time.monotonic()+44
    while time.monotonic()<until:
        r=call("result",{"id":job})
        if r["state"]=="done":return r["result"]
        time.sleep(1)
    raise TimeoutError("No approval or result")
if __name__=="__main__":
    print(json.dumps(call("status",{}) if len(sys.argv)==1 else run(json.loads(sys.argv[1])),indent=2))

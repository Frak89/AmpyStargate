"""Authenticated single-instance HTTPS relay + Streamable HTTP MCP. TLS is terminated by the hosting proxy."""
import asyncio, base64, hmac, json, os, re, time
from contextlib import asynccontextmanager
from starlette.applications import Starlette
from starlette.requests import Request
from starlette.responses import JSONResponse
from starlette.routing import Route, Mount
from mcp.server.fastmcp import FastMCP, Image
from mcp.server.transport_security import TransportSecuritySettings
from relay import Relay

def make_app(device_token, operator_token, host):
    token_re=r"[A-Za-z0-9._~+/=-]{32,256}"
    if not all(re.fullmatch(token_re,t) for t in (device_token,operator_token)) or device_token==operator_token:
        raise ValueError("Configure two independent secrets, 32-256 characters")
    if not host or "/" in host or ":" in host:
        raise ValueError("Set AMPY_PUBLIC_HOST to the public hostname")
    relay=Relay()
    keys={"device":device_token,"operator":operator_token}
    def authenticated(req,role):
        return hmac.compare_digest(req.headers.get("authorization","").encode(),("Bearer "+keys[role]).encode())
    async def api(request):
        role=request.path_params["role"]
        if role not in keys or not authenticated(request,role):
            return JSONResponse({"error":"unauthorized"},401,headers={"Cache-Control":"no-store"})
        try:
            if request.headers.get("content-type","").split(";")[0]!="application/json":
                raise ValueError("JSON required")
            data=bytearray()
            async for chunk in request.stream():
                if len(data)+len(chunk)>2_000_000: return JSONResponse({"error":"body too large"},413)
                data.extend(chunk)
            obj=json.loads(data)
            if not isinstance(obj,dict):raise ValueError("object required")
            return JSONResponse(relay.call(role,request.path_params["action"],obj),headers={"Cache-Control":"no-store"})
        except (ValueError,TypeError,KeyError):
            return JSONResponse({"error":"invalid request or unavailable session"},400,headers={"Cache-Control":"no-store"})
    async def health(request):return JSONResponse({"ok":True,"service":"AmpyStargate Remote"})
    mcp=FastMCP("AmpyStargate Android",stateless_http=True,json_response=True,
        streamable_http_path="/mcp",
        transport_security=TransportSecuritySettings(enable_dns_rebinding_protection=True,
            allowed_hosts=[host,host+":443","localhost:*","127.0.0.1:*"],
            allowed_origins=["https://"+host]))
    async def run(command):
        try:job=relay.call("operator","submit",{"command":command})["id"]
        except ValueError:return {"ok":False,"message":"No active control session or device busy; authorize on Android first."}
        deadline=time.monotonic()+44
        while time.monotonic()<deadline:
            result=relay.call("operator","result",{"id":job})
            if result["state"]=="done":return result["result"]
            await asyncio.sleep(.5)
        return {"ok":False,"message":"No approved result"}
    @mcp.tool()
    def android_status()->dict:
        """Check whether the device is online and whether a control session is authorized; never unlocks the phone."""
        try:return relay.call("operator","status",{})
        except ValueError:return {"online":False}
    @mcp.tool()
    async def android_screen():
        """Request one screenshot of the selected app; user must approve on the phone."""
        r=await run({"action":"screen"})
        if r.get("ok") and r.get("jpeg"):return Image(data=base64.b64decode(r["jpeg"],validate=True),format="jpeg")
        return str(r)
    def validate(*coords):
        if not all(.02<=v<=.98 for v in coords):raise ValueError("Coordinates must be within 0.02 and 0.98")
    @mcp.tool()
    async def android_tap(x:float,y:float)->dict:
        """Request one tap relative to the selected app window. Local approval required."""
        validate(x,y)
        return await run({"action":"tap","x":x,"y":y})
    @mcp.tool()
    async def android_swipe(x:float,y:float,x2:float,y2:float)->dict:
        """Request one swipe relative to the selected app window. Local approval required."""
        validate(x,y,x2,y2)
        return await run({"action":"swipe","x":x,"y":y,"x2":x2,"y2":y2})
    @mcp.tool()
    async def android_back()->dict:
        """Request one Back action; local approval required."""
        return await run({"action":"back"})
    mcp_app=mcp.streamable_http_app()
    async def authorized_mcp(scope,receive,send):
        if scope["type"]!="http":return
        req=Request(scope,receive)
        if not authenticated(req,"operator"):
            await JSONResponse({"error":"unauthorized"},401,headers={"WWW-Authenticate":"Bearer","Cache-Control":"no-store"})(scope,receive,send)
            return
        await mcp_app(scope,receive,send)
    @asynccontextmanager
    async def lifespan(app):
        async with mcp.session_manager.run():yield
    return Starlette(routes=[Route("/health",health),Route("/v1/{role}/{action}",api,methods=["POST"]),Mount("/",app=authorized_mcp)],lifespan=lifespan)

def create_app():
    return make_app(os.environ["AMPY_DEVICE_TOKEN"],os.environ["AMPY_OPERATOR_TOKEN"],os.environ.get("AMPY_PUBLIC_HOST") or os.environ["RENDER_EXTERNAL_HOSTNAME"])

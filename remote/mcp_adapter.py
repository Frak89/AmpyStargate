"""Optional local STDIO adapter for an MCP-capable agent. Not a public MCP endpoint."""
from mcp.server.fastmcp import FastMCP, Image
from client import call,run
import base64
mcp=FastMCP("AmpyStargate Android")
@mcp.tool()
def android_status():
    """Check the selected Android device's consent session."""
    return call("status",{})
@mcp.tool()
def android_screen():
    """Request a single screenshot of the user-selected app. Requires local approval."""
    r=run({"action":"screen"})
    if r.get("ok") and r.get("jpeg"):return Image(data=base64.b64decode(r["jpeg"]),format="jpeg")
    return str(r)
@mcp.tool()
def android_tap(x:float,y:float):
    """Request one tap, normalized 0..1 relative to the selected app. Requires local approval."""
    return run({"action":"tap","x":x,"y":y})
@mcp.tool()
def android_swipe(x:float,y:float,x2:float,y2:float):
    """Request one swipe in selected app, normalized coordinates. Requires local approval."""
    return run({"action":"swipe","x":x,"y":y,"x2":x2,"y2":y2})
@mcp.tool()
def android_back():
    """Request Back from selected app. Requires local approval."""
    return run({"action":"back"})
if __name__=="__main__":mcp.run(transport="stdio")

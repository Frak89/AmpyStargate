import unittest
import json
import threading
import time
from concurrent.futures import ThreadPoolExecutor
from starlette.testclient import TestClient
from cloud import make_app
class CloudTests(unittest.TestCase):
    def assert_tool_result(self, payload, expected):
        self.assertFalse(payload.get("isError",False),payload)
        # MCP permits structuredContent and/or JSON serialized in text content.
        # Validate the exact result, not just HTTP success.
        if "structuredContent" in payload:
            self.assertEqual(payload["structuredContent"],expected)
        else:
            blocks=payload.get("content",[])
            self.assertEqual(len(blocks),1,payload)
            self.assertEqual(blocks[0].get("type"),"text",payload)
            self.assertEqual(json.loads(blocks[0]["text"]),expected)
    def test_auth_and_protocol(self):
        d="d"*48;o="o"*48
        with TestClient(make_app(d,o,"testserver")) as c:
            self.assertEqual(c.get("/health").status_code,200)
            self.assertEqual(c.post("/v1/operator/status",json={}).status_code,401)
            self.assertEqual(c.post("/v1/operator/status",json={},headers={"Authorization":"Bearer "+d}).status_code,401)
            self.assertEqual(c.post("/mcp",json={}).status_code,401)
            h={"Authorization":"Bearer "+o,"Accept":"application/json, text/event-stream"}
            q={"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-03-26","capabilities":{},"clientInfo":{"name":"test","version":"1"}}}
            resp=c.post("/mcp",json=q,headers=h)
            self.assertEqual(resp.status_code,200,resp.text)
            self.assertIn("serverInfo",resp.json()["result"])
            resp=c.post("/mcp",json={"jsonrpc":"2.0","id":2,"method":"tools/list","params":{}},headers=h)
            self.assertEqual(resp.status_code,200,resp.text)
            self.assertEqual({x["name"] for x in resp.json()["result"]["tools"]},{"android_status","android_screen","android_tap","android_swipe","android_back"})
            s=c.post("/v1/device/start",json={"package":"org.example.demo"},headers={"Authorization":"Bearer "+d}).json()
            self.assertIn("session",s)
            self.assertEqual(c.post("/v1/operator/status",json={},headers=h).json()["package"],"org.example.demo")
    def test_mcp_command_roundtrip(self):
        d="d"*48;o="o"*48
        with TestClient(make_app(d,o,"testserver")) as c:
            device={"Authorization":"Bearer "+d}
            operator={"Authorization":"Bearer "+o,"Accept":"application/json, text/event-stream"}
            session=c.post("/v1/device/start",json={"package":"org.example.demo"},headers=device).json()["session"]
            def call(name,args,id):
                return c.post("/mcp",json={"jsonrpc":"2.0","id":id,"method":"tools/call","params":{"name":name,"arguments":args}},headers=operator)
            def next_job():
                until=time.monotonic()+10
                while time.monotonic()<until:
                    response=c.post("/v1/device/next",json={"session":session},headers=device)
                    self.assertEqual(response.status_code,200,response.text)
                    job=response.json().get("job")
                    if job:return job
                    time.sleep(.05)
                self.fail("MCP command not delivered")
            with ThreadPoolExecutor(max_workers=1) as pool:
                for approved,request_id in [(True,10),(False,11)]:
                    future=pool.submit(call,"android_tap",{"x":.4,"y":.6},request_id)
                    job=next_job()
                    self.assertEqual(job["command"],{"action":"tap","x":.4,"y":.6})
                    self.assertFalse(future.done())
                    self.assertIsNone(c.post("/v1/device/next",json={"session":session},headers=device).json()["job"])
                    result={"ok":approved,"message":"Gesto completato" if approved else "Rifiutato"}
                    response=c.post("/v1/device/result",json={"session":session,"id":job["id"],"result":result},headers=device)
                    self.assertEqual(response.status_code,200,response.text)
                    response=future.result(timeout=10)
                    self.assertEqual(response.status_code,200,response.text)
                    payload=response.json()["result"]
                    self.assertFalse(payload.get("isError",False),payload)
                    self.assert_tool_result(payload,result)
            c.post("/v1/device/stop",json={"session":session},headers=device)
            response=call("android_status",{},12)
            self.assert_tool_result(response.json()["result"],{"online":False})
    def test_distinct_tokens(self):
        with self.assertRaises(ValueError):make_app("x"*48,"x"*48,"testserver")
if __name__=="__main__":unittest.main()

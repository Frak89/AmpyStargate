import unittest
from starlette.testclient import TestClient
from cloud import make_app
class CloudTests(unittest.TestCase):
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
    def test_distinct_tokens(self):
        with self.assertRaises(ValueError):make_app("x"*48,"x"*48,"testserver")
if __name__=="__main__":unittest.main()

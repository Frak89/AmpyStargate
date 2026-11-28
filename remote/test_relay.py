import unittest
from relay import Relay
class RelayTests(unittest.TestCase):
    def test_roundtrip(self):
        r=Relay()
        with self.assertRaises(ValueError):r.call("operator","submit",{"command":{"action":"tap"}})
        s=r.call("device","start",{"package":"org.example.demo"})["session"]
        with self.assertRaises(ValueError):r.call("device","next",{"session":"bad"})
        job=r.call("operator","submit",{"command":{"action":"screen"}})["id"]
        self.assertEqual(r.call("device","next",{"session":s})["job"]["id"],job)
        self.assertIsNone(r.call("device","next",{"session":s})["job"])
        with self.assertRaises(ValueError):r.call("operator","submit",{"command":{"action":"tap"}})
        r.call("device","result",{"session":s,"id":job,"result":{"ok":False}})
        self.assertEqual(r.call("operator","result",{"id":job})["result"],{"ok":False})
        r.call("device","stop",{"session":s})
        with self.assertRaises(ValueError):r.call("operator","status",{})
    def test_allowlist(self):
        r=Relay();r.call("device","start",{"package":"org.example.demo"})
        with self.assertRaises(ValueError):r.call("operator","submit",{"command":{"action":"shell"}})
if __name__=="__main__":unittest.main()

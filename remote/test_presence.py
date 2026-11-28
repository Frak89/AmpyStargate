import unittest,time
from relay import Relay
class PresenceTests(unittest.TestCase):
    def test_standby_and_consent(self):
        r=Relay()
        r.call("device","presence",{"presence_id":"p"})
        self.assertEqual(r.call("operator","status",{}),{"online":True,"control_authorized":False,"state":"standby"})
        with self.assertRaises(ValueError):r.call("operator","submit",{"command":{"action":"screen"}})
        s=r.call("device","start",{"package":"org.example.demo"})["session"]
        self.assertTrue(r.call("operator","status",{})["control_authorized"])
        r.call("device","stop",{"session":s})
        self.assertFalse(r.call("operator","status",{})["control_authorized"])
        r.call("device","presence_stop",{"presence_id":"p"})
        with self.assertRaises(ValueError):r.call("operator","status",{})
    def test_expiry(self):
        r=Relay();r.call("device","presence",{"presence_id":"p"})
        r.presence["seen"]=time.monotonic()-76
        with self.assertRaises(ValueError):r.call("operator","status",{})
if __name__=="__main__":unittest.main()

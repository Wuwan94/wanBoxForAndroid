import pathlib
import unittest
import xml.etree.ElementTree as ET


class SubscriptionConnectionSettingsTest(unittest.TestCase):
    def test_connection_choice_is_exposed_but_not_automatically_persisted(self):
        main = pathlib.Path(__file__).resolve().parents[1] / "app/src/main"
        ns = "{http://schemas.android.com/apk/res-auto}"
        root = ET.parse(main / "res/xml/global_preferences.xml")
        matching = [e for e in root.iter() if e.get(ns + "key") == "subscriptionConnectionPolicy"]
        self.assertEqual(len(matching), 1)
        self.assertEqual(matching[0].get(ns + "persistent"), "false")
        fragment = (main / "java/io/nekohasekai/sagernet/ui/SettingsPreferenceFragment.kt").read_text()
        self.assertIn('"defaultSubscriptionUserAgent", "subscriptionConnectionPolicy"', fragment)

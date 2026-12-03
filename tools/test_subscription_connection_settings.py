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


class SubscriptionProxyRoutingTest(unittest.TestCase):
    def setUp(self):
        self.main = pathlib.Path(__file__).resolve().parents[1] / "app/src/main"

    def test_raw_updater_routes_through_subscription_policy(self):
        raw = (self.main / "java/io/nekohasekai/sagernet/group/RawUpdater.kt").read_text()
        self.assertIn("SubscriptionPolicy.fromPreference", raw)
        self.assertIn(".fetch {", raw)
        self.assertNotIn("falling back to direct network", raw)
        self.assertNotIn("useProxy = false", raw)

    def test_config_builder_forces_dedicated_inbound_to_proxy(self):
        builder = (self.main / "java/io/nekohasekai/sagernet/fmt/ConfigBuilder.kt").read_text()
        self.assertIn("TAG_SUB_FETCH", builder)
        self.assertIn("subscriptionFetchPort", builder)
        self.assertIn("inbound = listOf(TAG_SUB_FETCH)", builder)

    def test_wan_http_supports_loopback_proxy_route(self):
        wan = (self.main / "java/io/nekohasekai/sagernet/core/WanHttp.kt").read_text()
        self.assertIn("Proxy.Type.HTTP", wan)
        self.assertIn("127.0.0.1", wan)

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
        ui = main / "java/io/nekohasekai/sagernet/ui"
        sections = (ui / "SettingsSections.kt").read_text()
        self.assertIn('"defaultSubscriptionUserAgent", "subscriptionConnectionPolicy"', sections)
        fragment = (ui / "SettingsPreferenceFragment.kt").read_text()
        self.assertIn("findPreference<Preference>(Key.SUBSCRIPTION_CONNECTION_POLICY)", fragment)


class SubscriptionProxyRoutingTest(unittest.TestCase):
    """Wiring checks only.

    The behaviour of the fetch path (credentials, UID gate, fail-closed preflight,
    fallback classification) is asserted by the Kotlin tests in
    app/src/test/java/io/nekohasekai/sagernet/group and by
    app/src/androidTest/java/io/nekohasekai/sagernet/SubscriptionFetchInboundSecurityTest.
    These checks exist so a refactor cannot silently drop the wiring.
    """

    def setUp(self):
        self.main = pathlib.Path(__file__).resolve().parents[1] / "app/src/main"

    def test_raw_updater_verifies_the_peer_before_sending_any_url(self):
        raw = (self.main / "java/io/nekohasekai/sagernet/group/RawUpdater.kt").read_text()
        self.assertIn("SubscriptionPolicy.fromPreference", raw)
        self.assertIn("SubscriptionFetchEndpointStore.load()", raw)
        self.assertIn("SubscriptionFetchPreflight.verify(stored)", raw)
        # A2: an untrusted peer aborts instead of retrying with another user agent.
        self.assertIn("catch (untrusted: SubscriptionFetchPreflight.UntrustedPeerException)", raw)
        # A3: every attempt owns its timeout; the shared outer wrapper is gone.
        self.assertIn("setCallTimeout(ATTEMPT_TIMEOUT_SECONDS", raw)
        self.assertNotIn("withTimeoutOrNull(60_000L)", raw)
        # The fixed port helper is gone.
        self.assertNotIn("DataStore.subscriptionFetchPort", raw)
        self.assertNotIn("falling back to direct network", raw)
        self.assertNotIn("useProxy = false", raw)

    def test_config_builder_gates_the_dedicated_inbound(self):
        builder = (self.main / "java/io/nekohasekai/sagernet/fmt/ConfigBuilder.kt").read_text()
        self.assertIn("TAG_SUB_FETCH", builder)
        self.assertIn("SubscriptionFetchEndpointStore.rotate(", builder)
        self.assertIn("user_id = listOf(managerUid)", builder)
        self.assertIn('action = "reject"', builder)
        self.assertIn("if (forExport) null else", builder)
        self.assertNotIn("subscriptionFetchPort", builder)

    def test_wan_http_authenticates_the_loopback_proxy_route(self):
        wan = (self.main / "java/io/nekohasekai/sagernet/core/WanHttp.kt").read_text()
        self.assertIn("Proxy.Type.HTTP", wan)
        self.assertIn("127.0.0.1", wan)
        self.assertIn("proxyAuthenticator", wan)
        self.assertIn('header("Proxy-Authorization"', wan)

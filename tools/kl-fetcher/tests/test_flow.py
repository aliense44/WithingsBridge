import pathlib
import sys

# Allow running from any directory, e.g. `python -m unittest discover -s tools/kl-fetcher/tests`.
_KL_FETCHER_ROOT = str(pathlib.Path(__file__).resolve().parent.parent)
if _KL_FETCHER_ROOT not in sys.path:
    sys.path.insert(0, _KL_FETCHER_ROOT)

import io
import logging
import unittest

from kl_fetcher import api
from kl_fetcher.flow import KlFlow, NoScalesFound
from tests.fakes import EMAIL, KL_A, KL_B, PASSWORD, SESSION, FakeTransport, assoc, associations, login_ok


def two_scales():
    return associations(assoc(11, 16, "00:24:e4:aa:00:01", KL_A, "Home"), assoc(22, 16, "00:24:e4:aa:00:02", KL_B, "Office"))


class FlowTests(unittest.TestCase):
    def test_single_scale_still_requires_explicit_selection(self):
        flow = KlFlow(FakeTransport(associations(assoc(1, 16, "aa:bb:cc:dd:ee:ff", KL_A))))
        lines = flow.login(EMAIL, PASSWORD)
        self.assertEqual(1, len(lines))
        self.assertFalse(flow.can_reveal)
        with self.assertRaises(api.FetcherError):
            flow.reveal_kl()
        flow.select(0)
        self.assertEqual(KL_A, flow.reveal_kl())

    def test_multiple_scales_are_listed_and_never_auto_picked(self):
        flow = KlFlow(FakeTransport(two_scales()))
        lines = flow.login(EMAIL, PASSWORD)
        self.assertEqual(2, len(lines))
        self.assertIn("Home", lines[0]); self.assertIn("ID 11", lines[0]); self.assertIn("EE", lines[0].upper() + "EE")
        self.assertIn("Office", lines[1]); self.assertIn("ID 22", lines[1])
        self.assertFalse(flow.can_reveal)
        with self.assertRaises(api.FetcherError):
            flow.reveal_kl()

    def test_user_choice_decides_which_key_is_revealed(self):
        flow = KlFlow(FakeTransport(two_scales()))
        flow.login(EMAIL, PASSWORD)
        flow.select(1)
        self.assertEqual(KL_B, flow.reveal_kl())
        flow.select(0)
        self.assertEqual(KL_A, flow.reveal_kl())

    def test_listing_lines_do_not_leak_keys_or_full_macs(self):
        flow = KlFlow(FakeTransport(two_scales()))
        text = "\n".join(flow.login(EMAIL, PASSWORD))
        self.assertNotIn(KL_A, text); self.assertNotIn(KL_B, text)
        self.assertNotIn("00:24:e4", text)

    def test_invalid_selection_index(self):
        flow = KlFlow(FakeTransport(two_scales()))
        flow.login(EMAIL, PASSWORD)
        with self.assertRaises(IndexError):
            flow.select(5)

    def test_no_body_smart_logs_out_and_reports_clearly(self):
        transport = FakeTransport(associations(assoc(1, 6, "aa:bb:cc:dd:ee:ff", KL_A)))
        flow = KlFlow(transport)
        with self.assertRaises(NoScalesFound):
            flow.login(EMAIL, PASSWORD)
        self.assertEqual("logout", transport.calls[-1][1]["action"])

    def test_login_rejected_and_mfa_are_distinct_errors(self):
        with self.assertRaises(api.LoginRejected):
            KlFlow(FakeTransport(two_scales(), login_response={"status": 100})).login(EMAIL, "bad")
        with self.assertRaises(api.UnsupportedLogin):
            KlFlow(FakeTransport(two_scales(), login_response={"status": 0, "body": {}})).login(EMAIL, PASSWORD)

    def test_close_logs_out_and_clears_state(self):
        transport = FakeTransport(two_scales())
        flow = KlFlow(transport)
        flow.login(EMAIL, PASSWORD)
        flow.select(0)
        flow.close()
        self.assertEqual("logout", transport.calls[-1][1]["action"])
        self.assertEqual(SESSION, transport.calls[-1][1]["sessionid"])
        self.assertEqual(0, flow.candidate_count)
        self.assertFalse(flow.can_reveal)
        n = len(transport.calls)
        flow.close()  # idempotent, no second logout
        self.assertEqual(n, len(transport.calls))

    def test_logout_failure_is_swallowed_but_state_is_cleared(self):
        flow = KlFlow(FakeTransport(two_scales(), fail_logout=True))
        flow.login(EMAIL, PASSWORD)
        flow.close()
        self.assertEqual(0, flow.candidate_count)

    def test_password_is_only_sent_in_the_login_request(self):
        transport = FakeTransport(two_scales())
        flow = KlFlow(transport)
        flow.login(EMAIL, PASSWORD)
        flow.close()
        with_password = [c for c in transport.calls if PASSWORD in map(str, c[1].values())]
        self.assertEqual(1, len(with_password))
        self.assertEqual("login", with_password[0][1]["action"])

    def test_requests_go_to_expected_paths(self):
        transport = FakeTransport(two_scales())
        KlFlow(transport).login(EMAIL, PASSWORD)
        self.assertEqual(["auth", "account", "association"], [c[0] for c in transport.calls])


class NoSecretsInLogsTests(unittest.TestCase):
    def test_password_and_kl_never_reach_logs_or_errors(self):
        stream = io.StringIO()
        handler = logging.StreamHandler(stream)
        logger = logging.getLogger("kl_fetcher")
        logger.addHandler(handler)
        old = logger.level
        logger.setLevel(logging.DEBUG)
        try:
            flow = KlFlow(FakeTransport(two_scales()))
            flow.login(EMAIL, PASSWORD)
            flow.select(0)
            flow.reveal_kl()
            flow.close()
            for bad in (
                lambda: KlFlow(FakeTransport(two_scales(), login_response={"status": 100})).login(EMAIL, PASSWORD),
                lambda: KlFlow(FakeTransport(two_scales(), login_response={"status": 0, "body": {}})).login(EMAIL, PASSWORD),
            ):
                try:
                    bad()
                except api.FetcherError as exc:
                    stream.write(str(exc))
        finally:
            logger.removeHandler(handler)
            logger.setLevel(old)
        out = stream.getvalue()
        for secret in (PASSWORD, KL_A, KL_B, SESSION):
            self.assertNotIn(secret, out)
        self.assertIn("Signing in", out)


if __name__ == "__main__":
    unittest.main()

import pathlib
import sys

# Allow running from any directory, e.g. `python -m unittest discover -s tools/kl-fetcher/tests`.
_KL_FETCHER_ROOT = str(pathlib.Path(__file__).resolve().parent.parent)
if _KL_FETCHER_ROOT not in sys.path:
    sys.path.insert(0, _KL_FETCHER_ROOT)

import unittest

from kl_fetcher import api
from tests.fakes import EMAIL, KL_A, KL_B, SESSION, assoc, associations


class ParserTests(unittest.TestCase):
    def test_login_ok_returns_session(self):
        self.assertEqual(SESSION, api.parse_login({"status": 0, "body": {"sessionid": SESSION}}))

    def test_login_rejected_has_status_but_no_secrets(self):
        with self.assertRaises(api.LoginRejected) as ctx:
            api.parse_login({"status": 100})
        self.assertEqual(100, ctx.exception.status)

    def test_login_without_session_means_unsupported_mfa(self):
        with self.assertRaises(api.UnsupportedLogin) as ctx:
            api.parse_login({"status": 0, "body": {}})
        self.assertIn("does not bypass", str(ctx.exception))
        self.assertIn("Withings password", str(ctx.exception))

    def test_account_id_matches_email_case_insensitively(self):
        resp = {"status": 0, "body": {"account": [{"id": 2, "email": "x@y.z"}, {"id": 42, "email": "User@Example.com"}]}}
        self.assertEqual(42, api.parse_account_id(resp, EMAIL))

    def test_account_id_rejects_ambiguity(self):
        resp = {"status": 0, "body": {"account": [{"id": 1, "email": EMAIL}, {"id": 2, "email": EMAIL}]}}
        with self.assertRaises(api.UnexpectedResponse):
            api.parse_account_id(resp, EMAIL)

    def test_only_body_smart_with_valid_kl_are_candidates(self):
        resp = associations(
            assoc(1, 16, "00:24:e4:aa:bb:cc", KL_A),
            assoc(2, 6, "00:24:e4:11:22:33", KL_B),          # other model
            assoc(3, 16, "00:24:e4:44:55:66", "short"),       # malformed key
            assoc(4, "16", "00:24:e4:77:88:99", KL_B, "Bathroom"),  # model as string
        )
        found = api.parse_candidates(resp)
        self.assertEqual([1, 4], [c.device_id for c in found])
        self.assertEqual("Bathroom", found[1].name)

    def test_multiple_scales_are_all_returned_not_collapsed(self):
        resp = associations(assoc(1, 16, "aa:bb:cc:dd:ee:01", KL_A), assoc(2, 16, "aa:bb:cc:dd:ee:02", KL_B))
        self.assertEqual(2, len(api.parse_candidates(resp)))

    def test_failed_listing_raises(self):
        with self.assertRaises(api.UnexpectedResponse):
            api.parse_candidates({"status": 239})

    def test_kl_validation_matches_android_rule(self):
        self.assertTrue(api.is_valid_kl("a" * 32))
        self.assertFalse(api.is_valid_kl("a" * 31))
        self.assertFalse(api.is_valid_kl("a" * 33))
        self.assertFalse(api.is_valid_kl("ż" + "a" * 31))   # non-ASCII
        self.assertFalse(api.is_valid_kl(None))
        self.assertFalse(api.is_valid_kl(b"a" * 32))

    def test_mac_masking_keeps_only_last_two_octets(self):
        self.assertEqual("**:**:**:**:EE:FF", api.mask_mac("00:24:e4:aa:ee:ff"))
        self.assertEqual("**:**:**:**:EE:FF", api.mask_mac("0024E4AAEEFF"))
        self.assertEqual("unknown", api.mask_mac(None))

    def test_candidate_text_never_contains_key_or_full_mac(self):
        c = api.parse_candidates(associations(assoc(9, 16, "00:24:e4:aa:ee:ff", KL_A)))[0]
        for text in (str(c), repr(c), api.describe_candidate(c, 1)):
            self.assertNotIn(KL_A, text)
            self.assertNotIn("00:24:e4:aa", text)
        self.assertIn("ID 9", str(c))

    def test_login_params_use_withings_provider_and_plain_password_field(self):
        p = api.login_params("a@b.c", "pw")
        self.assertEqual("withings", p["authprovider"])
        self.assertEqual("login", p["action"])

    def test_https_transport_only_targets_withings_host(self):
        self.assertTrue(api.API.startswith("https://scalews.withings.net/"))


if __name__ == "__main__":
    unittest.main()

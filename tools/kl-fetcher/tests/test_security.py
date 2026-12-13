"""Closing during sign-in, redirect policy, error hygiene and clipboard limit. All data is synthetic."""
import pathlib
import sys

# Allow running from any directory, e.g. `python -m unittest discover -s tools/kl-fetcher/tests`.
_KL_FETCHER_ROOT = str(pathlib.Path(__file__).resolve().parent.parent)
if _KL_FETCHER_ROOT not in sys.path:
    sys.path.insert(0, _KL_FETCHER_ROOT)


import io
import pathlib
import re
import threading
import unittest
import urllib.error
import urllib.request
import urllib.response
from email.message import Message

from kl_fetcher import api
from kl_fetcher.flow import KlFlow
from tests.fakes import EMAIL, KL_A, PASSWORD, SESSION, FakeTransport, assoc, associations, login_ok

ROOT = pathlib.Path(__file__).resolve().parent.parent


def one_scale():
    return associations(assoc(1, 16, "aa:bb:cc:dd:ee:ff", KL_A))


class BlockingLoginTransport(FakeTransport):
    """The login request does not return until released, like a slow network answer."""

    def __init__(self, *a, **kw):
        super().__init__(*a, **kw)
        self.login_started = threading.Event()
        self.release = threading.Event()

    def __call__(self, path, fields):
        if fields.get("action") == "login":
            self.calls.append((path, dict(fields)))
            self.login_started.set()
            assert self.release.wait(5)
            return login_ok()
        return super().__call__(path, fields)


def logouts(t):
    return [f for _, f in t.calls if f.get("action") == "logout"]


class CloseDuringLoginTests(unittest.TestCase):
    def run_login(self, flow, result):
        def work():
            try:
                flow.login(EMAIL, PASSWORD)
            except Exception as exc:  # noqa: BLE001
                result.append(exc)
        th = threading.Thread(target=work)
        th.start()
        return th

    def test_window_closed_while_login_request_is_in_flight_still_logs_out(self):
        t = BlockingLoginTransport(one_scale())
        flow = KlFlow(t)
        result = []
        th = self.run_login(flow, result)
        self.assertTrue(t.login_started.wait(5))
        closer = threading.Thread(target=flow.close, args=(5.0,))  # what the GUI does on close
        closer.start()
        closer.join(0.3)
        self.assertTrue(closer.is_alive(), "close() must wait for the in-flight sign-in")
        self.assertEqual([], logouts(t))  # no session id is known yet
        t.release.set()  # the answer arrives after the window was closed
        closer.join(5)
        th.join(5)
        self.assertFalse(closer.is_alive())
        self.assertEqual(1, len(logouts(t)))
        self.assertEqual(SESSION, logouts(t)[0]["sessionid"])
        self.assertEqual(1, len(result))
        self.assertIsInstance(result[0], api.LoginCancelled)
        self.assertEqual([], [f for _, f in t.calls if f.get("action") in ("get", "getbyaccountid")])
        self.assertFalse(flow.can_reveal)

    def test_close_without_wait_does_not_block_and_session_is_still_logged_out(self):
        t = BlockingLoginTransport(one_scale())
        flow = KlFlow(t)
        result = []
        th = self.run_login(flow, result)
        self.assertTrue(t.login_started.wait(5))
        flow.close()  # returns immediately
        t.release.set()
        th.join(5)
        self.assertEqual(1, len(logouts(t)))
        self.assertIsInstance(result[0], api.LoginCancelled)

    def test_login_after_close_is_refused_without_any_request(self):
        t = FakeTransport(one_scale())
        flow = KlFlow(t)
        flow.close()
        with self.assertRaises(api.LoginCancelled):
            flow.login(EMAIL, PASSWORD)
        self.assertEqual([], t.calls)

    def test_close_between_steps_logs_out_once(self):
        t = FakeTransport(one_scale())
        session = api.WithingsSession(t)
        original = t.__call__

        def closing(path, fields):
            out = original(path, fields)
            if fields.get("action") == "get":
                session.close()
            return out
        session._transport = closing
        with self.assertRaises(api.LoginCancelled):
            session.login_and_list(EMAIL, PASSWORD)
        self.assertEqual(1, len(logouts(t)))
        self.assertFalse(session.logged_in)

    def test_normal_close_still_logs_out_once_and_close_is_idempotent(self):
        t = FakeTransport(one_scale())
        flow = KlFlow(t)
        flow.login(EMAIL, PASSWORD)
        flow.close(); flow.close()
        self.assertEqual(1, len(logouts(t)))


class ErrorPathTests(unittest.TestCase):
    def assert_clean(self, exc):
        text = f"{exc!s} {exc!r}"
        for secret in (PASSWORD, SESSION, KL_A):
            self.assertNotIn(secret, text)

    def test_bad_api_responses_log_out_and_do_not_leak(self):
        class Bad(FakeTransport):
            def __init__(self, bad_assoc):
                super().__init__(bad_assoc)
        for bad in ({"status": 5}, {"status": 0, "body": "x"}, {"unexpected": KL_A}, []):
            t = Bad(bad)
            flow = KlFlow(t)
            with self.assertRaises(api.FetcherError) as cm:
                flow.login(EMAIL, PASSWORD)
            self.assert_clean(cm.exception)
            self.assertEqual(1, len(logouts(t)), bad)

    def test_unexpected_exception_type_also_logs_out(self):
        t = FakeTransport(one_scale())
        original = t.__call__

        def boom(path, fields):
            if fields.get("action") == "get":
                raise RuntimeError("boom")
            return original(path, fields)
        s = api.WithingsSession(boom)
        with self.assertRaises(RuntimeError):
            s.login_and_list(EMAIL, PASSWORD)
        self.assertEqual(1, len(logouts(t)))

    def test_rejected_login_and_unsupported_login_messages_are_clean(self):
        for resp in ({"status": 100}, {"status": 0, "body": {}}):
            with self.assertRaises(api.FetcherError) as cm:
                api.parse_login(resp)
            self.assert_clean(cm.exception)

    def test_transport_errors_do_not_leak_or_chain(self):
        class Raising(urllib.request.BaseHandler):
            def https_open(self, req):
                raise urllib.error.URLError(f"failed {req.data!r} {PASSWORD}")
        tr = api.HttpsTransport(opener=api.build_opener(None, Raising()))
        with self.assertRaises(api.NetworkError) as cm:
            tr("auth", api.login_params(EMAIL, PASSWORD))
        self.assert_clean(cm.exception)
        self.assertIsNone(cm.exception.__cause__)
        self.assertTrue(cm.exception.__suppress_context__)


class RedirectPolicyTests(unittest.TestCase):
    def handler(self):
        return api._SameHostHttpsRedirects()

    def request(self):
        return urllib.request.Request(f"{api.API}/auth", data=b"password=x", method="POST")

    def ask(self, code, target):
        return self.handler().redirect_request(self.request(), io.BytesIO(), code, "msg", Message(), target)

    def test_other_hosts_and_protocols_are_refused_for_every_status(self):
        targets = [
            "https://evil.example.com/cgi-bin/auth", "http://scalews.withings.net/cgi-bin/auth",
            "ftp://scalews.withings.net/x", "https://scalews.withings.net.evil.com/x",
            "https://evil.com/scalews.withings.net", "https://user:pw@scalews.withings.net/x",
            "https://scalews.withings.net:8443/x", "//evil.example.com/x", "file:///etc/passwd", "https://[bad/x",
        ]
        for code in (301, 302, 303, 307, 308):
            for target in targets:
                with self.assertRaises(api.NetworkError, msg=f"{code} {target}") as cm:
                    self.ask(code, target)
                self.assertNotIn("evil", str(cm.exception))

    def test_same_host_302_becomes_bodyless_get(self):
        req = self.ask(302, "https://scalews.withings.net/cgi-bin/auth2")
        self.assertEqual("https://scalews.withings.net/cgi-bin/auth2", req.full_url)
        self.assertIsNone(req.data)  # the password-bearing body is not replayed
        self.assertEqual("GET", req.get_method())
        self.assertIsNotNone(self.ask(303, f"https://{api.HOST}:443/cgi-bin/x"))

    def test_same_host_307_and_308_are_not_replayed_as_post(self):
        for code in (307, 308):
            with self.assertRaises(urllib.error.HTTPError):  # stdlib refuses; transport maps it to NetworkError
                self.ask(code, f"https://{api.HOST}/cgi-bin/auth")

    def redirecting(self, code, location):
        class Fake(urllib.request.HTTPSHandler):
            calls = []
            def https_open(self, req):
                Fake.calls.append(req.full_url)
                if len(Fake.calls) > 1:
                    ok = urllib.response.addinfourl(io.BytesIO(b'{"status":0}'), Message(), req.full_url, 200)
                    ok.msg = "OK"
                    return ok
                hdr = Message(); hdr["Location"] = location
                resp = urllib.response.addinfourl(io.BytesIO(b""), hdr, req.full_url, code)
                resp.msg = "redirect"
                return resp
        Fake.calls = []
        return Fake, api.HttpsTransport(opener=api.build_opener(None, Fake()))

    def test_end_to_end_307_and_308_to_other_host_never_reach_it(self):
        for code in (307, 308):
            fake, tr = self.redirecting(code, "https://evil.example.com/collect")
            with self.assertRaises(api.NetworkError):
                tr("auth", api.login_params(EMAIL, PASSWORD))
            self.assertEqual([f"{api.API}/auth"], fake.calls)

    def test_end_to_end_redirect_to_http_is_refused(self):
        fake, tr = self.redirecting(302, f"http://{api.HOST}/cgi-bin/auth")
        with self.assertRaises(api.NetworkError):
            tr("auth", api.login_params(EMAIL, PASSWORD))
        self.assertEqual(1, len(fake.calls))

    def test_end_to_end_same_host_302_is_followed_and_307_is_not_replayed(self):
        fake, tr = self.redirecting(302, f"https://{api.HOST}/cgi-bin/auth")
        self.assertEqual({"status": 0}, tr("auth", api.login_params(EMAIL, PASSWORD)))
        self.assertEqual(2, len(fake.calls))
        fake, tr = self.redirecting(307, f"https://{api.HOST}/cgi-bin/auth")
        with self.assertRaises(api.NetworkError):
            tr("auth", api.login_params(EMAIL, PASSWORD))
        self.assertEqual(1, len(fake.calls))

    def test_opener_has_only_https_handlers(self):
        names = {type(h).__name__ for h in api.build_opener(None, urllib.request.BaseHandler()).handlers}
        self.assertNotIn("HTTPHandler", names)
        self.assertNotIn("FileHandler", names)
        self.assertNotIn("FTPHandler", names)


class DocumentationAndClipboardTests(unittest.TestCase):
    def test_clipboard_limit_matches_documentation(self):
        gui = (ROOT / "kl_fetcher" / "gui.py").read_text(encoding="utf-8")
        self.assertEqual("60_000", re.search(r"^CLIPBOARD_CLEAR_MS = ([\d_]+)", gui, re.M).group(1))
        self.assertIn("self.after(CLIPBOARD_CLEAR_MS, self._clear_clipboard_if_ours)", gui)
        self.assertIn("self.clipboard_get() == self._copied_value", gui)  # never clears foreign clipboard content
        self.assertIn("60 seconds", (ROOT / "README.md").read_text(encoding="utf-8"))

    def test_close_handler_waits_for_inflight_login(self):
        gui = (ROOT / "kl_fetcher" / "gui.py").read_text(encoding="utf-8")
        self.assertIn("args=(CLOSE_WAIT_S,)", gui)

    def test_docs_do_not_promise_memory_zeroing(self):
        for path in (ROOT / "README.md", ROOT / "kl_fetcher" / "api.py", ROOT / "NOTICE.md"):
            text = path.read_text(encoding="utf-8").lower()
            for line in text.splitlines():
                if re.search(r"zero|wipe|overwrit|erase|scrub", line):
                    self.assertRegex(line, r"cannot|not claim|no guarantee|not guarantee|can't", f"{path.name}: {line}")
            self.assertNotRegex(text, r"clears[^.\n]*from[^.\n]*memory")


if __name__ == "__main__":
    unittest.main()

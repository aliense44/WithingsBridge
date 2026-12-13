"""Synthetic Withings responses. All identifiers, e-mails and keys here are fake."""

KL_A = "A" * 8 + "b" * 8 + "1" * 8 + "Z" * 8        # 32 ASCII characters
KL_B = "q" * 32
PASSWORD = "S3cret-Password!"
EMAIL = "user@example.com"
SESSION = "synthetic-session-token"


def login_ok():
    return {"status": 0, "body": {"sessionid": SESSION}}


def account_ok():
    return {"status": 0, "body": {"account": [{"id": 7, "email": EMAIL}, {"id": 8, "email": "other@example.com"}]}}


def assoc(device_id, model, mac, kl, name=None):
    entry = {"deviceid": device_id, "kl": kl, "deviceproperties": {"model": model, "macaddress": mac}}
    if name:
        entry["devicename"] = name
    return entry


def associations(*entries):
    return {"status": 0, "body": {"associations": list(entries)}}


class FakeTransport:
    """Records every call so tests can inspect exactly what would be sent."""

    def __init__(self, assoc_response, login_response=None, fail_logout=False):
        self.calls = []
        self._assoc = assoc_response
        self._login = login_response or login_ok()
        self._fail_logout = fail_logout

    def __call__(self, path, fields):
        self.calls.append((path, dict(fields)))
        action = fields.get("action")
        if action == "login":
            return self._login
        if action == "get":
            return account_ok()
        if action == "getbyaccountid":
            return self._assoc
        if action == "logout":
            if self._fail_logout:
                from kl_fetcher.api import NetworkError
                raise NetworkError("offline")
            return {"status": 0}
        raise AssertionError(f"unexpected action {action}")

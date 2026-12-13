"""Unofficial Withings account API client used only to read the KL key of the user's own WBS13 scale.

The endpoints below are undocumented and unofficial. They were identified from the MIT-licensed project
https://github.com/pierosavi/withings-local (see NOTICE.md) and may change or stop working at any time.

Security rules enforced here:
* credentials are sent only to the fixed Withings HTTPS host, with certificate and host name verification;
* HTTP redirects are only followed within https://scalews.withings.net; any other target is refused;
* the password is never stored on any object and never logged; the Withings session id lives in memory only;
* the KL key is never logged, never written to disk and never part of an exception message;
* every Withings session that gets created is logged out, also when the window is closed during a request.

Python strings are immutable and managed by the garbage collector, so this module can drop its references to
secrets but cannot guarantee that their bytes are physically overwritten in process memory.
"""

from __future__ import annotations

import json
import logging
import ssl
import threading
import urllib.error
import urllib.parse
import urllib.request
from dataclasses import dataclass, field
from typing import Callable, Optional

log = logging.getLogger("kl_fetcher")

HOST = "scalews.withings.net"
API = f"https://{HOST}/cgi-bin"
COMMON = {"appname": "wiscale", "apppfm": "android", "appliver": "202609240"}
BODY_SMART_MODEL_ID = 16  # Withings Body Smart (WBS13)
KL_LENGTH = 32

# A transport takes (path, form fields) and returns the decoded JSON object.
Transport = Callable[[str, dict], dict]


class FetcherError(Exception):
    """Base class. Messages never contain credentials, session ids or KL keys."""


class NetworkError(FetcherError):
    pass


class LoginRejected(FetcherError):
    def __init__(self, status: Optional[int] = None) -> None:
        super().__init__("Withings rejected the e-mail or password.")
        self.status = status


class UnsupportedLogin(FetcherError):
    """Login succeeded without a session (for example an e-mail code or two-step verification is required)."""

    def __init__(self) -> None:
        super().__init__(
            "This account needs a login method that this tool does not support (for example an e-mail code or "
            "two-step verification). The tool does not bypass it. You may first need to set a Withings password "
            "for the account."
        )


class LoginCancelled(FetcherError):
    def __init__(self) -> None:
        super().__init__("Sign-in was cancelled.")


class UnexpectedResponse(FetcherError):
    pass


class InvalidKl(FetcherError):
    pass


@dataclass(frozen=True)
class ScaleCandidate:
    """One Body Smart (WBS13) found on the account. The key is excluded from repr/str on purpose."""

    device_id: Optional[int]
    model_id: int
    mac: Optional[str] = field(repr=False)
    name: Optional[str]
    kl: str = field(repr=False, compare=False)

    def __str__(self) -> str:
        return describe_candidate(self)


def mask_mac(mac: Optional[str]) -> str:
    """Show only the last two octets, for example '**:**:**:**:EE:FF'."""
    if not mac:
        return "unknown"
    digits = "".join(ch for ch in mac if ch.isalnum()).upper()
    if len(digits) < 4:
        return "**:**:**:**:**:**"
    tail = digits[-4:]
    return f"**:**:**:**:{tail[:2]}:{tail[2:]}"


def describe_candidate(c: ScaleCandidate, index: Optional[int] = None) -> str:
    prefix = f"{index}. " if index is not None else ""
    name = c.name or "Body Smart (WBS13)"
    dev = f"ID {c.device_id}" if c.device_id is not None else "ID unknown"
    return f"{prefix}{name} · {dev} · MAC {mask_mac(c.mac)}"


def is_valid_kl(value: object) -> bool:
    """Same rule the Android app enforces: exactly 32 characters, all ASCII."""
    return isinstance(value, str) and len(value) == KL_LENGTH and all(ord(ch) <= 0x7F for ch in value)


# --- request parameter builders -------------------------------------------------------------------------------

def login_params(email: str, password: str) -> dict:
    return {
        **COMMON, "action": "login", "email": email, "authprovider": "withings", "password": password,
        "duration": 900, "typename": "mobile", "os": "android",
    }


def account_params(session: str) -> dict:
    return {**COMMON, "action": "get", "sessionid": session, "enrich": "t"}


def association_params(session: str, account_id: int) -> dict:
    return {**COMMON, "action": "getbyaccountid", "sessionid": session, "accountid": account_id, "type": -1, "enrich": "t"}


def logout_params(session: str) -> dict:
    return {**COMMON, "action": "logout", "sessionid": session}


# --- response parsers -----------------------------------------------------------------------------------------

def _find(obj, key):
    if isinstance(obj, dict):
        for k, v in obj.items():
            if k == key:
                yield v
            yield from _find(v, key)
    elif isinstance(obj, list):
        for v in obj:
            yield from _find(v, key)


def parse_login(resp: dict) -> str:
    if not isinstance(resp, dict):
        raise UnexpectedResponse("Unexpected login response.")
    status = resp.get("status")
    if status != 0:
        raise LoginRejected(status if isinstance(status, int) else None)
    session = next(_find(resp, "sessionid"), None)
    if not session or not isinstance(session, str):
        raise UnsupportedLogin()
    return session


def parse_account_id(resp: dict, email: str) -> int:
    if not isinstance(resp, dict) or resp.get("status") != 0:
        raise UnexpectedResponse("Could not identify the Withings account.")
    body = resp.get("body")
    body = body if isinstance(body, dict) else {}
    accounts = body.get("account") or body.get("accounts") or []
    if isinstance(accounts, dict):
        accounts = [accounts]
    if not isinstance(accounts, list):
        raise UnexpectedResponse("Unexpected account response.")
    candidates = [a for a in accounts if isinstance(a, dict) and a.get("id") is not None]
    wanted = email.strip().casefold()
    matches = [a for a in candidates if isinstance(a.get("email"), str) and a["email"].strip().casefold() == wanted]
    if not matches and len(candidates) == 1 and not candidates[0].get("email"):
        matches = candidates
    if len(matches) != 1:
        raise UnexpectedResponse("Could not uniquely identify the Withings account.")
    raw = matches[0]["id"]
    if isinstance(raw, bool) or not str(raw).isdigit():
        raise UnexpectedResponse("Invalid account id in the response.")
    return int(raw)


def _as_int(value) -> Optional[int]:
    if isinstance(value, bool):
        return None
    if isinstance(value, int):
        return value
    if isinstance(value, str) and value.isdigit():
        return int(value)
    return None


def parse_candidates(resp: dict, model_id: int = BODY_SMART_MODEL_ID) -> list[ScaleCandidate]:
    """All Body Smart scales on the account that carry a well-formed KL key. Never picks one for the user."""
    if not isinstance(resp, dict) or resp.get("status") != 0:
        raise UnexpectedResponse("Could not list the devices of the account.")
    entries = []
    for found in _find(resp, "associations"):
        entries.extend(found if isinstance(found, list) else [found])
    result: list[ScaleCandidate] = []
    for entry in entries:
        if not isinstance(entry, dict):
            continue
        props = entry.get("deviceproperties")
        props = props if isinstance(props, dict) else {}
        model = _as_int(props.get("model", props.get("modelid")))
        if model != model_id:
            continue
        kl = entry.get("kl")
        if not is_valid_kl(kl):
            continue
        mac = props.get("macaddress") or props.get("mac") or entry.get("mac")
        name = entry.get("devicename") or props.get("name") or entry.get("name")
        result.append(
            ScaleCandidate(
                device_id=_as_int(entry.get("deviceid")),
                model_id=model,
                mac=mac if isinstance(mac, str) else None,
                name=name.strip() if isinstance(name, str) and name.strip() else None,
                kl=kl,
            )
        )
    return result


# --- transport -------------------------------------------------------------------------------------------------

class _SameHostHttpsRedirects(urllib.request.HTTPRedirectHandler):
    """Follows a redirect only when it stays on https://scalews.withings.net (default port, no embedded credentials).

    Applies to every redirect status. The standard library never re-sends a POST body for 307 and 308 (those end as
    an HTTP error) and turns 301-303 into a body-less GET, so credentials are not replayed even on the trusted host.
    The refusal message deliberately does not repeat the target URL.
    """

    def redirect_request(self, req, fp, code, msg, headers, newurl):
        try:
            parts = urllib.parse.urlsplit(newurl)
            port = parts.port
        except ValueError:
            raise NetworkError("Withings tried to redirect the request to an invalid address; refused.") from None
        if (
            parts.scheme != "https"
            or parts.hostname != HOST
            or port not in (None, 443)
            or parts.username is not None
            or parts.password is not None
        ):
            raise NetworkError("Withings tried to redirect the request to another address; refused.")
        return super().redirect_request(req, fp, code, msg, headers, newurl)


def build_opener(context: ssl.SSLContext, https_handler: Optional[urllib.request.BaseHandler] = None):
    """HTTPS only (no http, ftp or file handlers) with the same-host redirect policy above."""
    opener = urllib.request.OpenerDirector()
    for handler in (
        urllib.request.ProxyHandler(),
        https_handler or urllib.request.HTTPSHandler(context=context),
        urllib.request.HTTPDefaultErrorHandler(),
        _SameHostHttpsRedirects(),
        urllib.request.HTTPErrorProcessor(),
    ):
        opener.add_handler(handler)
    return opener


class HttpsTransport:
    """POSTs form fields to the fixed Withings host with the default, verifying TLS context."""

    def __init__(self, timeout: float = 20.0, opener=None) -> None:
        self._timeout = timeout
        self._context = ssl.create_default_context()  # certificate chain and host name verified
        self._opener = opener or build_opener(self._context)

    def __call__(self, path: str, fields: dict) -> dict:
        url = f"{API}/{path.lstrip('/')}"
        if urllib.parse.urlsplit(url).hostname != HOST:  # defence in depth; the base URL is a constant
            raise NetworkError("Refusing to contact an unexpected host.")
        data = urllib.parse.urlencode(fields).encode("utf-8")
        request = urllib.request.Request(url, data=data, method="POST", headers={"User-Agent": "WithingsBridgeKlFetcher/1"})
        try:
            with self._opener.open(request, timeout=self._timeout) as response:
                payload = response.read()
        except FetcherError:
            raise
        except urllib.error.HTTPError as exc:
            raise NetworkError(f"Withings answered with HTTP {exc.code}.") from None
        except (urllib.error.URLError, OSError, ssl.SSLError):
            # Do not chain the original error: it may include request details.
            raise NetworkError("Could not reach Withings securely (network or certificate problem).") from None
        try:
            decoded = json.loads(payload.decode("utf-8"))
        except (UnicodeDecodeError, ValueError):
            raise UnexpectedResponse("Withings returned data that is not valid JSON.") from None
        if not isinstance(decoded, dict):
            raise UnexpectedResponse("Unexpected response shape.")
        return decoded


# --- session ---------------------------------------------------------------------------------------------------

class WithingsSession:
    """Short-lived, memory-only session. Always call close(); it logs out and drops every reference to secrets.

    close() may be called from another thread while login_and_list() is still waiting for a response. The session
    id that arrives later is then logged out by the login thread itself, so no session outlives close().
    """

    def __init__(self, transport: Optional[Transport] = None) -> None:
        self._transport: Transport = transport or HttpsTransport()
        self._lock = threading.Lock()
        self._closed = False
        self._busy = False
        self._idle = threading.Event()
        self._idle.set()
        self._session: Optional[str] = None
        self._candidates: list[ScaleCandidate] = []

    @property
    def logged_in(self) -> bool:
        return self._session is not None

    def login_and_list(self, email: str, password: str) -> list[ScaleCandidate]:
        """Signs in and returns the candidate scales. The password is used for this one request only."""
        with self._lock:
            if self._closed:
                raise LoginCancelled()
            if self._busy:
                raise FetcherError("A sign-in is already in progress.")
            self._busy = True
            self._idle.clear()
        try:
            return self._login_and_list(email.strip(), password)
        finally:
            with self._lock:
                self._busy = False
                self._idle.set()

    def _login_and_list(self, email: str, password: str) -> list[ScaleCandidate]:
        log.info("Signing in to Withings.")
        session = parse_login(self._transport("auth", login_params(email, password)))
        with self._lock:
            cancelled = self._closed
            if not cancelled:
                self._session = session
        if cancelled:  # window closed while the request was in flight: do not leave this login behind
            self._logout(session)
            raise LoginCancelled()
        try:
            self._checkpoint()
            account_id = parse_account_id(self._transport("account", account_params(session)), email)
            self._checkpoint()
            resp = self._transport("association", association_params(session, account_id))
            candidates = parse_candidates(resp)
            with self._lock:
                if self._closed:
                    raise LoginCancelled()
                self._candidates = candidates
        except BaseException:  # API errors, malformed answers, cancellation or anything unexpected
            self.close()
            raise
        log.info("Found %d Body Smart scale(s).", len(candidates))
        return list(candidates)

    def _checkpoint(self) -> None:
        if self._closed:
            raise LoginCancelled()

    def _logout(self, session: str) -> None:
        try:
            self._transport("auth", logout_params(session))
        except Exception:  # best effort; never surface request details
            log.info("Logout request failed; the login will expire on its own.")

    def close(self, wait: float = 0.0) -> None:
        """Cancels any sign-in, logs out (best effort) and drops references to secrets; it cannot wipe memory.

        With wait > 0 it also waits up to that many seconds for an in-flight sign-in request to finish, so its
        late session is logged out before the program exits.
        """
        with self._lock:
            self._closed = True
            session, self._session = self._session, None
            self._candidates = []
        if session:
            self._logout(session)
        if wait > 0:
            self._idle.wait(wait)

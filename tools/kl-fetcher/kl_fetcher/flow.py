"""GUI-independent flow: login, explicit scale choice, deliberate KL reveal. Fully unit-testable."""

from __future__ import annotations

from typing import Optional

from .api import (
    FetcherError, InvalidKl, ScaleCandidate, Transport, WithingsSession, describe_candidate, is_valid_kl,
)


class NoScalesFound(FetcherError):
    def __init__(self) -> None:
        super().__init__("No Withings Body Smart (WBS13, model ID 16) with a KL key was found on this account.")


class KlFlow:
    def __init__(self, transport: Optional[Transport] = None) -> None:
        self._session = WithingsSession(transport)
        self._candidates: list[ScaleCandidate] = []
        self._selected: Optional[int] = None
        self._revealed = False

    # -- steps ------------------------------------------------------------------------------------------------
    def login(self, email: str, password: str) -> list[str]:
        """Returns display lines (masked MACs, no keys) for the scales found. Nothing is selected yet."""
        self._candidates = self._session.login_and_list(email, password)
        self._selected = None
        self._revealed = False
        if not self._candidates:
            self.close()
            raise NoScalesFound()
        return [describe_candidate(c, i + 1) for i, c in enumerate(self._candidates)]

    @property
    def candidate_count(self) -> int:
        return len(self._candidates)

    def select(self, index: int) -> None:
        """The user must choose explicitly; there is no default, even when only one scale was found."""
        if not 0 <= index < len(self._candidates):
            raise IndexError("No such scale.")
        self._selected = index
        self._revealed = False

    @property
    def can_reveal(self) -> bool:
        return self._selected is not None

    def reveal_kl(self) -> str:
        """Returns the KL key of the explicitly selected scale after a conscious user action."""
        if self._selected is None:
            raise FetcherError("Choose a scale first.")
        kl = self._candidates[self._selected].kl
        if not is_valid_kl(kl):
            raise InvalidKl("The key returned by Withings has an unexpected format.")
        self._revealed = True
        return kl

    def close(self, wait: float = 0.0) -> None:
        """Cancels a running sign-in and logs out; wait > 0 blocks (up to that many seconds) for an in-flight request."""
        self._session.close(wait)
        self._candidates = []
        self._selected = None
        self._revealed = False

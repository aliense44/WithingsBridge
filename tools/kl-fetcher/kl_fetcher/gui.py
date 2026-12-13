"""Small tkinter GUI. Nothing is written to disk; the password field is cleared right after sign-in."""

from __future__ import annotations

import queue
import threading
import tkinter as tk
from tkinter import ttk
from typing import Callable, Optional

from .api import FetcherError
from .flow import KlFlow

CLIPBOARD_CLEAR_MS = 60_000
CLOSE_WAIT_S = 45.0  # time allowed for an in-flight sign-in to finish and be logged out when the window is closed

WARNING = (
    "Unofficial tool. It uses undocumented Withings services that may change or stop working. "
    "Your password is sent only to Withings over HTTPS and is never stored."
)
MFA_HINT = (
    "Accounts that sign in only with an e-mail code or two-step verification are not supported. "
    "You may first need to set a Withings password for the account."
)


class App(tk.Tk):
    def __init__(self) -> None:
        super().__init__()
        self.title("Withings Bridge KL Fetcher")
        self.minsize(520, 460)
        self._flow: Optional[KlFlow] = None
        self._events: "queue.Queue[Callable[[], None]]" = queue.Queue()
        self._clip_job: Optional[str] = None
        self._copied_value: Optional[str] = None
        self._build()
        self.protocol("WM_DELETE_WINDOW", self._on_close)
        self.after(100, self._pump)

    # -- layout -----------------------------------------------------------------------------------------------
    def _build(self) -> None:
        pad = {"padx": 12, "pady": 4}
        ttk.Label(self, text=WARNING, wraplength=490, foreground="#8a4b00").pack(anchor="w", **pad)
        ttk.Label(self, text=MFA_HINT, wraplength=490).pack(anchor="w", **pad)

        form = ttk.Frame(self)
        form.pack(fill="x", **pad)
        ttk.Label(form, text="Withings e-mail").grid(row=0, column=0, sticky="w")
        self.email = ttk.Entry(form, width=40)
        self.email.grid(row=0, column=1, sticky="ew", padx=6, pady=2)
        ttk.Label(form, text="Withings password").grid(row=1, column=0, sticky="w")
        self.password = ttk.Entry(form, width=40, show="\u2022")
        self.password.grid(row=1, column=1, sticky="ew", padx=6, pady=2)
        form.columnconfigure(1, weight=1)
        self.password.bind("<Return>", lambda _e: self._login())
        self.login_btn = ttk.Button(self, text="Sign in and list scales", command=self._login)
        self.login_btn.pack(anchor="w", **pad)

        self.status = ttk.Label(self, text="", wraplength=490)
        self.status.pack(anchor="w", **pad)

        ttk.Label(self, text="Choose your scale (MAC addresses are masked)").pack(anchor="w", **pad)
        self.listbox = tk.Listbox(self, height=5, exportselection=False, activestyle="dotbox")
        self.listbox.pack(fill="x", **pad)
        self.listbox.bind("<<ListboxSelect>>", lambda _e: self._on_select())

        self.show_btn = ttk.Button(self, text="Show KL key", command=self._show, state="disabled")
        self.show_btn.pack(anchor="w", **pad)
        self.kl_var = tk.StringVar()
        self.kl_entry = ttk.Entry(self, textvariable=self.kl_var, state="readonly", width=44, font=("Consolas", 11))
        self.kl_entry.pack(anchor="w", **pad)
        buttons = ttk.Frame(self)
        buttons.pack(anchor="w", **pad)
        self.copy_btn = ttk.Button(buttons, text="Copy KL to clipboard", command=self._copy, state="disabled")
        self.copy_btn.pack(side="left")
        self.hide_btn = ttk.Button(buttons, text="Hide KL", command=self._hide, state="disabled")
        self.hide_btn.pack(side="left", padx=8)
        ttk.Label(
            self,
            text="After copying, the key is in the Windows clipboard. Paste it into Withings Bridge, then clear the "
                 "clipboard (it is cleared automatically after 60 seconds only while this window stays open).",
            wraplength=490,
        ).pack(anchor="w", **pad)

    # -- helpers ----------------------------------------------------------------------------------------------
    def _pump(self) -> None:
        while True:
            try:
                self._events.get_nowait()()
            except queue.Empty:
                break
        self.after(100, self._pump)

    def _set_status(self, text: str, error: bool = False) -> None:
        self.status.configure(text=text, foreground="#b00020" if error else "")

    def _worker(self, work: Callable[[], None]) -> None:
        threading.Thread(target=work, daemon=True).start()

    # -- actions ----------------------------------------------------------------------------------------------
    def _login(self) -> None:
        email, password = self.email.get().strip(), self.password.get()
        if not email or not password:
            self._set_status("Enter the e-mail and password of your Withings account.", True)
            return
        self.password.delete(0, tk.END)  # the password leaves the widget immediately
        self._reset_result()
        self.login_btn.state(["disabled"])
        self._set_status("Signing in to Withings\u2026")
        if self._flow is not None:
            self._flow.close()
        flow = KlFlow()
        self._flow = flow

        def work() -> None:
            try:
                lines = flow.login(email, password)
            except FetcherError as exc:
                self._events.put(lambda m=str(exc): self._login_failed(m))
            except Exception:  # never show raw exception text: it could contain request details
                self._events.put(lambda: self._login_failed("Unexpected error while signing in."))
            else:
                self._events.put(lambda: self._login_ok(lines))

        self._worker(work)

    def _login_failed(self, message: str) -> None:
        self.login_btn.state(["!disabled"])
        self._set_status(message, True)

    def _login_ok(self, lines: list[str]) -> None:
        self.login_btn.state(["!disabled"])
        self.listbox.delete(0, tk.END)
        for line in lines:
            self.listbox.insert(tk.END, line)
        if len(lines) > 1:
            self._set_status(f"Found {len(lines)} scales. Choose the one you want to use.")
        else:
            self._set_status("Found 1 scale. Select it in the list to continue.")

    def _on_select(self) -> None:
        selection = self.listbox.curselection()
        if self._flow is None or not selection:
            return
        self._flow.select(int(selection[0]))
        self._hide()
        self.show_btn.state(["!disabled"])

    def _show(self) -> None:
        if self._flow is None:
            return
        try:
            kl = self._flow.reveal_kl()
        except FetcherError as exc:
            self._set_status(str(exc), True)
            return
        self.kl_var.set(kl)
        self.copy_btn.state(["!disabled"])
        self.hide_btn.state(["!disabled"])
        self._set_status("KL shown. Use the copy button; do not share this key.")

    def _hide(self) -> None:
        self.kl_var.set("")
        self.copy_btn.state(["disabled"])
        self.hide_btn.state(["disabled"])

    def _copy(self) -> None:
        kl = self.kl_var.get()
        if not kl:
            return
        self.clipboard_clear()
        self.clipboard_append(kl)
        self.update()
        self._copied_value = kl
        if self._clip_job:
            self.after_cancel(self._clip_job)
        self._clip_job = self.after(CLIPBOARD_CLEAR_MS, self._clear_clipboard_if_ours)
        self._set_status("The KL key is now in the Windows clipboard. Paste it into Withings Bridge on your phone.")

    def _clear_clipboard_if_ours(self) -> None:
        try:
            if self._copied_value and self.clipboard_get() == self._copied_value:
                self.clipboard_clear()
        except tk.TclError:
            pass
        self._copied_value = None
        self._clip_job = None

    def _reset_result(self) -> None:
        self.listbox.delete(0, tk.END)
        self._hide()
        self.show_btn.state(["disabled"])

    def _on_close(self) -> None:
        self.password.delete(0, tk.END)
        self.email.delete(0, tk.END)
        self._hide()
        self.withdraw()  # hide the window at once; logout may need a moment if a sign-in is still in flight
        flow, self._flow = self._flow, None
        if flow is not None:
            # close() cancels a pending sign-in; a session created after this point is logged out by the login thread,
            # and waiting here keeps the process alive until that has happened (or the wait budget has run out).
            t = threading.Thread(target=flow.close, args=(CLOSE_WAIT_S,), daemon=True)
            t.start()
            t.join(timeout=CLOSE_WAIT_S + 5)
        self.destroy()


def main() -> None:
    App().mainloop()

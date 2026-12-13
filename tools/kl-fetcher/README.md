# Withings Bridge KL Fetcher

A small Windows (and any Python 3.10+ with tkinter) desktop tool that reads the KL key of your own
Withings Body Smart (WBS13) scale from your Withings account, so you can paste it into the Withings Bridge
Android app.

> Unofficial. This tool uses undocumented Withings web services (found by studying the MIT-licensed
> [withings-local](https://github.com/pierosavi/withings-local), see [NOTICE.md](NOTICE.md)). Withings can change or
> block them at any time, and then the tool stops working. It is not affiliated with Withings.

## What it does

1. You enter your Withings e-mail and password (password field is hidden).
2. The tool signs in directly to `https://scalews.withings.net` with verified TLS and lists your devices.
3. It keeps only Body Smart scales (model ID 16) that carry a well-formed KL key (exactly 32 ASCII characters).
4. You choose the scale yourself from a list (name, device ID, masked MAC). The tool never picks one for you, even
   when only one is found, and never picks "the first of several".
5. Only after you press "Show KL key" is the key displayed; "Copy KL to clipboard" copies it. The key is then in the
   Windows clipboard. The tool clears the clipboard after 60 seconds if it is still open and the clipboard still holds
   the key; if you close the tool earlier the key stays in the clipboard until you replace or clear it (Win+V).
6. Closing the window cancels a running sign-in, logs out from Withings (also when the sign-in answer arrives after the window was closed, within a 45 second wait) and clears the e-mail, password and key fields. The tool drops its references to these values, but Python cannot guarantee that the bytes are physically overwritten in process memory; the tool does not claim that.

## What it never does

- It never stores the password, the Withings session or the KL key (no files, no registry, no settings, no cache).
- It never writes the password or KL to logs or error messages. Error texts are generic by design.
- It talks to no server other than Withings: no intermediary, no analytics, nothing is uploaded to GitHub or to the
  Withings Bridge project.
- It needs no administrator rights.
- It does not bypass two-step verification (see limitations).

## Run from source

```
cd tools/kl-fetcher
python main.py
```

Only the Python standard library is used (tkinter, urllib, ssl). On Linux install the `python3-tk` package.

## Build the Windows EXE

On Windows with Python 3.10+:

```
cd tools\kl-fetcher
build_exe.bat
```

This creates a virtual environment, installs PyInstaller, runs the tests and builds
`dist\Withings Bridge KL Fetcher.exe` (one file, no console window, no admin rights). The EXE is not signed, so
Windows SmartScreen may warn. Prefer building it yourself from the source you can read, or compare the SHA-256 of a
downloaded EXE against one you built. This EXE was not built or run on Windows by the author of this change; build and
try it before relying on it.

## Tests

```
cd tools/kl-fetcher
python -m unittest discover -s tests -t . -v
```

The same suite also runs from the repository root: `python -m unittest discover -s tools/kl-fetcher/tests -v`.

The tests use synthetic, mocked Withings responses (no network, no real account). They cover response parsing, the
KL format check, multiple-scale selection, masked MACs, logout/clear on close (including closing during a running sign-in), the same-host HTTPS redirect policy, and that the password, KL and session
never reach logs or error text. The GUI itself and the live Withings login are not covered by automated tests.

## Limitations

- Accounts that sign in only with an e-mail code or two-step verification cannot be used: the tool shows a clear
  message and does not try to work around it. You may need to set a Withings password for the account first. Other
  login methods (for example Apple/Google sign-in) are not supported and were not tested.
- The unofficial endpoints, field names and the application version string they expect can change at any time.
- Only Body Smart (model ID 16) is considered. A device without a KL in the response is not listed.
- The live login flow has not been verified against a real Withings account by the author of this change.

## Security notes

- Treat KL like a password; anyone with it and the scale can talk to the scale locally.
- Download this tool only from the Withings Bridge project repository. Never type your Withings password into a copy
  obtained anywhere else.
- Paste the key into the Android app promptly. The app stores it encrypted with Android Keystore.

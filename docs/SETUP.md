# Setup guide

The first-run wizard has nine steps. Only the KL key and a tested scale connection are needed for a verified setup; the rest is optional
and can be skipped and changed later in Settings.

1. Language: Polski or English. Remembered; change it later in Settings. On Android 13+ it also appears in the system per-app language settings.
2. Welcome: supported model is Withings Body Smart WBS13. Support for other models is not confirmed.
3. KL key: choose "I already have the KL key" (paste it), "Get KL on a computer" (instructions for the Windows KL Fetcher) or "What is KL
   and why do I need it?". The key is validated (exactly 32 ASCII characters) and stored encrypted with Android Keystore.
4. Scale: stage A and B instructions from [WBS13_PAIRING.md](WBS13_PAIRING.md), then "Detect and test the connection" with live status.
5. Profiles: map WPP numeric IDs to local profiles by hand; guests stay unassigned.
6. Health Connect (optional).
7. Automatic synchronization (optional).
8. Background work (optional): battery optimization status, a button that opens the system battery settings, a re-check button and, on
   Samsung phones, the One UI path Settings, Battery, Background usage limits, Never sleeping apps (add Withings Bridge). The app does not request
   the `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` permission and does not promise background delivery. See the Android
   [Doze and App Standby](https://developer.android.com/training/monitoring-device-state/doze-standby) documentation.
9. Summary: language, KL, scale, Health Connect, automatic sync and battery status. The setup is reported as verified only when KL is verified
   and the connection to the scale was tested; otherwise the app says what is missing and still lets you in.

## Getting the KL key

Withings does not document a way to read KL. The optional [KL Fetcher](../tools/kl-fetcher/README.md) reads it from your own Withings account
through unofficial, undocumented Withings web services; it can stop working at any time and cannot sign in to accounts that require an e-mail
code or two-step verification. The Android app never asks for your Withings password.

## Supported scales and limits

- Supported model: Withings Body Smart WBS13. No other model is confirmed.
- Whole-body measurement only: the WBS13 does not measure body segments (arms, legs, trunk) and the app shows none.
- Background synchronization depends on Android and the phone manufacturer and is not guaranteed.
- Not verified on hardware in this change: pairing dialog behaviour, KL Fetcher live login, background delivery, Health Connect export.

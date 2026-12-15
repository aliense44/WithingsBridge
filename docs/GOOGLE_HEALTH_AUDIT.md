# Google Health API audit for two-account export

This document records the version 2.3.0 audit. It is not a claim that two Google accounts are implemented in Withings Bridge.

## Result

Two-account Google export is **not implemented** in 2.3.0. A genuine feature could not be delivered as a ready open-source app feature under the current project conditions without a real Google Cloud/OAuth configuration, consent handling, secure token storage, data-type checks, duplicate protection and end-to-end testing on two authorized accounts. None of those account tests were performed. No fake account selector or placeholder export was added.

Health Connect, Google Health API and Google Fit are different systems:

- Health Connect is a local, device-level Android store. Adding two Google accounts to one phone does not create two independent Health Connect stores.
- Google Health API is a separate Google OAuth/account service.
- Google Fit is a separate, older product and is not the basis for this work.

## E8 answers

1. **Can two Google accounts be chosen in one installation?** Not in this release. Separate OAuth grants might be technically storable per local profile, but the project has no configured OAuth client, verified consent flow or tested two-account implementation.
2. **Can data be sent separately to a Mati account and an Ania account?** Not in this release. There is no account-to-profile mapping, token vault or routing code.
3. **Can this work without a second Withings Bridge installation?** The intended scenario needs one installation and two Google authorizations. That scenario was not implemented or verified; do not treat the current Health Connect export as account routing.
4. **Is a backend needed?** The audit did not establish a tested end-to-end no-backend design. Google requires a Google Cloud project and OAuth client setup; verification and security requirements apply. Any future design must be decided and tested against the chosen OAuth client type rather than assumed.
5. **What measurement types are supported?** Official Google Health documentation lists Weight and Body Fat among supported data types with write operations. It does not follow that every Withings Bridge parameter is supported. No unsupported Withings value may be sent under another name. Health Connect exports remain unchanged.
6. **What Google authorization and verification is required?** The setup requires a Google Cloud project, OAuth client configuration, the relevant health scopes and Google's app-verification process. Public distribution can require OAuth verification and, where applicable, a security assessment. Unverified apps are limited to a small test-user set. These are real operational requirements and costs, not hidden implementation details.
7. **What can end-user apps see?** Data written to an authorized Google account can be visible to applications and services authorized for that account. With a shared phone, Health Connect is still one local store, so profile consent does not create account isolation.
8. **Does this realize the requested scenario?** Not in 2.3.0. The requested automatic two-account routing is not available, and no account connection was tested.

## Current Health Connect behavior

The existing Health Connect integration remains independent and unchanged:

- It is local to the Android device.
- Profile export consent is separate from record assignment and Android permissions.
- Export consent defaults to off; the app does not silently enable Ania's export to the shared store.
- Existing Health Connect records are not deleted by this audit or by the app's local profile settings.
- The UI continues to describe Health Connect as the local device store. A future Google Health integration would need a separate, explicit destination description.

## Concrete alternative

Until a real Google Health integration is built and verified, use the local history as the source of truth and export a profile-specific CSV from Settings, then import that file into the intended health service on the correct account. This is manual and does not provide automatic two-account routing, but it avoids mixing Ania's and Mati's data and does not require shipping OAuth secrets. A future automatic implementation must add a real per-profile OAuth connection, verified account identity, encrypted token storage, supported-type filtering, idempotent export status and retry handling, with separate consent for each destination.

## Official references

- [Google Health setup](https://developers.google.com/health/setup)
- [Google Health data types](https://developers.google.com/health/data-types)
- [Google Health scopes](https://developers.google.com/health/scopes)
- [Google Health app verification](https://developers.google.com/health/app-verification)
- [Google Health endpoints](https://developers.google.com/health/endpoints)
- [Health Connect overview](https://developer.android.com/health-and-fitness/health-connect)

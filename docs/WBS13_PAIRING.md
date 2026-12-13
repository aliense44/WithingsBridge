# WBS13 pairing: audit and instructions

This page answers how Withings Bridge starts Bluetooth pairing with a Withings Body Smart (WBS13), based on a read-through of
`ScaleBleClient` (`requestBond`, `bondReceiver`, `rediscoverAfterBond`). It is a code analysis only.
**Nothing here was tested on a real WBS13 in this change.** Items that depend on the scale or on Android behaviour are marked
"needs hardware verification".

## Audit of the existing implementation

| Question | Answer from the code |
| --- | --- |
| Does the app initiate pairing? | Not up front. It connects over GATT, discovers services and writes the notification descriptor (CCCD) of the WPP characteristic. Pairing is requested only when that write fails with `GATT_INSUFFICIENT_AUTHENTICATION` or `GATT_INSUFFICIENT_ENCRYPTION`. |
| When is `createBond()` called? | In `requestBond()`, after the checks: the `BLUETOOTH_CONNECT` permission (API 31+), the current bond state is read, and the bond is not already `BOND_BONDED`. If the device is already `BOND_BONDING` the app only waits; otherwise it calls `device.createBond()`. A `false` return fails the sync with a pairing-start error. |
| Is a native dialog shown? | The app shows no custom dialog. `createBond()` hands pairing to the Android system, which shows its own pairing UI when the scale requires user interaction. Whether the WBS13 asks for interaction at all needs hardware verification. |
| Does the user type the 6-digit code in the system dialog? | The community project [withings-local](https://github.com/pierosavi/withings-local) reports that the WBS13 shows a 6-digit code on its display that the user enters on the host. That the Android dialog presents the same entry field, rather than a confirmation, needs hardware verification. The app does not read or send the code; Android does. |
| Is `ACTION_PAIRING_REQUEST` needed? | No. That broadcast is for apps that want to answer the pairing request themselves (`setPin`, `setPairingConfirmation`), which needs privileged permissions for confirmation on current Android versions. The system dialog is the intended path, so no extra receiver or PIN injection was added. |
| Is the implementation correct? | The flow is sound: it registers a non-exported `ACTION_BOND_STATE_CHANGED` receiver, filters by the connected device address, sets a 90 s timeout (`BOND_TIMEOUT_MS`), avoids a duplicate `createBond()` while bonding, and cleans up the receiver and timeout when the session ends. No change was made. Android may also start bonding by itself when the security-required error arrives; the `BOND_BONDING` check makes the explicit call harmless in that case (needs hardware verification of which path really happens). |
| What happens after success? | On `BOND_BONDED` the app clears the timeout, reports that pairing finished, waits 500 ms and rediscovers services (the attribute table can change after bonding), then repeats the notification setup and continues with the WPP challenge/response and measurement retrieval in the same session. |
| What happens on reject or timeout? | `BOND_NONE` while waiting (the user or the scale refused) ends the session with a pairing failure and the message to confirm the code on the phone. After 90 s without a result the session fails with a timeout message. If the system already reports `BOND_BONDED` yet the scale still rejects the secured channel, the sync fails with "the scale rejected the secured Bluetooth channel"; removing the stale pairing in Android Bluetooth settings and trying again is the likely remedy (needs hardware verification). |

## Instructions for users

### Stage A: switch the scale to local Bluetooth (Withings app)

Following the withings-local README (tested there with Withings app 26.40; menu names depend on the app version and language):

1. In the Withings app open the scale page and tap Wi-Fi configuration.
2. Press and hold the button under the scale for about 3 seconds until the configuration screen appears on the phone.
3. Tap Other options, then I don't have a Wi-Fi.

A short press on the scale opens its on-scale menu; avoid the Reset entry there, because it wipes the scale setup. Withings Bridge
cannot change the scale Wi-Fi configuration; this stage is done in the Withings app only.

### Stage B: pair with Android (Withings Bridge)

1. Turn Bluetooth on and allow the Nearby devices permission.
2. Step on the scale or press its button, then start the detection in Withings Bridge.
3. When the scale requires pairing, the app starts it and Android shows its system pairing dialog. If it asks for a code, enter the
   6-digit code shown on the scale display.
4. After pairing the app reconnects and continues the synchronization on its own.

Needs hardware verification: the exact system dialog, the code entry, how long the code stays valid, and the "Setup failed" message that
withings-local reports the scale may show afterwards (described there as harmless).

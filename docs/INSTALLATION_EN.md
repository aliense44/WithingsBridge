# Complete first-installation guide

This guide walks through a first installation of Withings Bridge with a Withings Body Smart WBS13 scale and an Android phone. It is written for someone who has not used Bluetooth tools, APKs, Python or Health Connect before.

Withings Bridge is an independent local-sync app. It reads measurements from the scale over Bluetooth and keeps the history on the phone. It does not use a Withings cloud account for synchronization. The only supported scale model in this repository is the **Withings Body Smart WBS13**. Other models are not claimed to work.

The guide has three separate pieces:

1. The official Withings app is used to set up the scale and the Withings account.
2. KL Fetcher is a separate Windows desktop tool used only to retrieve the association key (KL) from your own Withings account.
3. Withings Bridge is the Android app that reads measurements locally from the scale.

Do not confuse a person configured in the official Withings app with a local profile in Withings Bridge. They are separate. Withings Bridge receives numeric WPP identifiers from the scale and you must map them to local profiles yourself.

## Before you begin

Read these points before changing anything:

- Use only the Withings Body Smart WBS13. The app does not claim support for other Withings scales.
- Keep the scale's existing configuration. Do not press **Reset** on the scale and do not reset the scale as a troubleshooting step.
- Do not uninstall the official Withings app merely to make Withings Bridge work. If you later need the official app, its account and scale configuration should still be there.
- Do not uninstall Withings Bridge or clear its app data to fix a problem. That can remove local measurements, profiles and settings.
- Do not disable Google Play Protect, SmartScreen, antivirus or other system protections to install either tool.
- The KL key is a secret. Treat it like a password. Never send it in a chat, e-mail, GitHub issue or screenshot.
- The Android app never asks for your Withings password. Do not type a Withings password into Withings Bridge.
- You need internet access for the official Withings login and for KL retrieval. Local Bluetooth synchronization does not need the KL Fetcher to stay installed or running.

## Current Windows KL Fetcher availability

There is currently **no published, ready-to-run Windows EXE** for KL Fetcher in this repository. The repository contains the source code and a Windows build script, but no EXE in the repository, no EXE asset in the current GitHub Releases, and no GitHub Actions artifact containing one.

Do not download an EXE from a third-party website, file-sharing site or an unknown message. A copy obtained elsewhere may contain malware or may steal the Withings password.

If you are not able to build the tool yourself, stop at that point and ask a technical person to build it from this repository, or ask the project to publish a verified EXE in a separate controlled task. Do not use an unverified copy.

## What you need

- A Withings Body Smart WBS13 scale.
- An Android phone running Android 10 or newer with Bluetooth.
- The official Withings app from Google Play and a Withings account that has access to the scale.
- Internet access during the Withings login and KL retrieval.
- A Windows computer if you will use KL Fetcher. The computer needs Python 3.10 or newer only for the source-build route described below.
- A way to move the 32-character KL from the Windows computer to the phone that you trust. For example, you can type it carefully or use a clipboard-sharing feature you trust. Do not use a public chat or e-mail.

## Prepare the scale in the official Withings app

1. Install the official Withings app from Google Play. Use the official listing, not a copy from another website.
2. Open the app and create a Withings account, or sign in to the account that already has access to the scale.
3. Add the Body Smart WBS13 scale and complete its initial setup in the official app. Follow the instructions shown by Withings. The official Body Smart support section is at [Withings Support: Body Smart](https://support.withings.com/hc/en-us/sections/14077489085713-Body-Smart).
4. Complete any firmware or Wi-Fi setup requested by the official app. Withings Bridge does not configure the scale's Wi-Fi.
5. If more than one person uses the scale, configure the users in the official Withings app. At the time of writing, Withings Support describes opening **Devices**, finding the scale and using **Share Device**. For another adult account, the support article describes **Invite a Relative**; for a child it describes **Create a Child Profile**. Menu names and availability can differ between app versions and regions. Check the current official article before relying on a label: [Withings Support: setting up your scale for multiple users](https://support.withings.com/hc/en-us/articles/32171105397137-Scales-Setting-up-your-scale-for-multiple-users).
6. Weigh yourself once after adding or changing a user, so the scale can learn or refresh that person's assignment. Follow the official app's user-selection instructions if it asks which person is weighing.
7. Check that the official app shows the measurement for the intended person. If it records the reading as **GUEST**, an unknown user or the wrong person, fix the user setup in the official app before continuing. Do not rely on body weight or other measurement values to identify a person in Withings Bridge later.

The official Withings account, the names shown there and the scale's WPP numeric identifiers are not automatically copied into Withings Bridge. You will create local profiles and map the numeric identifiers later.

## Switch the WBS13 to local Bluetooth

This is the scale-side preparation described in [WBS13 pairing notes](WBS13_PAIRING.md). It is based on the community `withings-local` project and its testing with Withings app version 26.40. The exact menus can differ.

This procedure is hardware-dependent and has not been verified by this project on a real WBS13. Do not treat it as a guaranteed official Withings procedure.

1. Open the scale page in the official Withings app.
2. Tap **Wi-Fi configuration**.
3. Press and hold the button underneath the scale for approximately three seconds, until the configuration screen appears on the phone.
4. Select **Other options**.
5. Select **I don't have a Wi-Fi**.

Withings Bridge cannot change the scale's Wi-Fi settings. This stage is done only in the official Withings app.

Important: a short press on the scale opens its on-scale menu. Avoid the **Reset** entry there. Reset can erase the scale configuration.

## Avoid Bluetooth conflicts with the official app

After the initial official setup, the official Withings app may try to communicate with the scale at the same time as Withings Bridge. Closing the official app is a reasonable precaution, but it is not proven to be a technical requirement for every phone.

On a Samsung phone with a typical Android/One UI layout, you can optionally do this:

1. Open Android **Settings**.
2. Open **Apps**.
3. Select **Withings**.
4. Tap **Force stop**.
5. Open **Permissions** for the Withings app.
6. On Android 12 or newer, you can optionally revoke **Nearby devices**. On Android 10 or 11, the relevant permission may be **Location** instead.

Do not uninstall the official Withings app. Do not delete the Withings account. Do not reset the scale. Do not switch Bluetooth off globally. Do not revoke Bluetooth or Nearby devices permission from Withings Bridge itself. If you later want to use the official Withings app again, restore its permission in Android settings.

Menu names vary by Android version, Samsung One UI version and language. The exact labels above are a guide, not a promise that every phone shows the same words.

## Obtain the KL key with KL Fetcher

KL is a 32-character ASCII secret used by the local WPP authentication between the scale and the phone. Withings does not document an official way to display it. KL Fetcher is a separate Windows desktop application. It is not part of the Android app and is not an Android application.

The tool signs in to your own Withings account, talks directly to Withings over HTTPS, and lists supported scales. It is unofficial and uses undocumented Withings services. Withings may change or block those services, and then the tool may stop working.

### If you already have a trusted KL

If you already obtained the KL through a method you trust, you can skip the Windows tool and enter the key in the Android app. Do not use a KL that was posted publicly or sent by an unknown person.

### Build the Windows EXE when no ready EXE is published

There is currently no published EXE, so this is the only documented way to get the Windows program from this repository. This route requires more technical work than a normal download-and-run program. It has not been built or run on Windows by the author of this documentation, so the result still needs to be checked by the person building it.

1. Open the official [Withings Bridge GitHub repository](https://github.com/aliense44/WithingsBridge).
2. Use the repository's **Code** button and choose **Download ZIP**. Do not use a ZIP from another website.
3. Extract the downloaded ZIP to a normal folder, for example your Desktop or Documents folder.
4. Install Python 3.10 or newer from the official [Python for Windows download page](https://www.python.org/downloads/windows/). Use the official Python installer, not a third-party bundle.
5. During Python installation, if the installer offers **Add python.exe to PATH**, enable it. The build script calls `python`, so this option helps the script find Python on a typical Windows installation.
6. Open the extracted project folder.
7. Open the `tools` folder and then the `kl-fetcher` folder. You should see `build_exe.bat`, `main.py`, `requirements-build.txt` and the `kl_fetcher` folder.
8. Double-click `build_exe.bat`. Do not run it from an unknown copy of the repository.
9. A terminal window opens. The script creates a local build environment, installs the build dependency PyInstaller, runs the Python tests and then builds the EXE. The process can take several minutes and needs internet access for the Python packages.
10. If the script succeeds, the exact output path is:
    `tools\kl-fetcher\dist\Withings Bridge KL Fetcher.exe`
11. Open that EXE to start the tool. The EXE is unsigned. Windows SmartScreen may warn about an unsigned program. Do not disable SmartScreen or antivirus. If you did not build the file yourself from the official source, stop and do not run it.

The build script does not need administrator rights and does not upload the project or your credentials anywhere. If the build fails, do not download a random EXE from a third-party site. Ask a technical person to help with the build or wait for a verified project release.

### Use the KL Fetcher interface

The current Windows interface has these controls:

- **Withings e-mail**
- **Withings password**
- **Sign in and list scales**
- A scale selection list
- **Show KL key**
- **Copy KL to clipboard**
- **Hide KL**

The sequence is:

1. Enter the e-mail address of the Withings account that has access to the scale in **Withings e-mail**.
2. Enter that account's password in **Withings password**.
3. Click **Sign in and list scales**.
4. Wait for the tool to sign in and list supported scales. The list shows a scale name, device ID and masked MAC address. A masked MAC looks like `**:**:**:**:EE:FF`; the full address is not shown.
5. Identify the correct scale by its name, device ID and masked MAC address. Do not choose a scale just because it is the first one.
6. Select the correct scale manually in the list.
7. Click **Show KL key**.
8. Click **Copy KL to clipboard**.
9. Return to the Android phone and paste the key into Withings Bridge.

The tool never selects a scale automatically, even if it finds only one. Only Body Smart WBS13 scales with model ID 16 and a valid 32-character KL are listed. Other models are not presented as supported.

### KL Fetcher login limitations and security

Read these limitations before using the tool:

- Accounts that require an e-mail login code or two-step verification are not supported. The tool does not bypass two-step verification.
- Apple sign-in, Google sign-in and other alternative login methods are not supported by the current implementation.
- You may need to set a regular Withings password for the account first, where Withings allows it.
- If the account does not list the scale, check that you signed in to the correct Withings account and that this account has access to the scale. A shared family member account may not have the same access as the account that owns the scale.
- The tool uses unofficial, undocumented Withings endpoints. Withings may change them and the tool may stop working.
- The tool is not an official Withings product.

The current source has these security behaviours:

- The password is sent directly to `scalews.withings.net` over HTTPS with certificate and host-name verification.
- The password, Withings session and KL are not saved to files, the Windows registry, logs or application settings.
- No intermediary project server or analytics service receives these values.
- The tool logs out when the application closes, on a best-effort basis. A failed logout is not shown as a guarantee.
- The KL is a secret and must be treated like a password.
- After copying, the tool attempts to clear the Windows clipboard after 60 seconds, but only while the application remains open and the clipboard still contains the copied key. If the application closes earlier, the key can remain in the clipboard until it is replaced or cleared.
- Python cannot guarantee that secret bytes are physically overwritten in process memory. The tool does not claim that guarantee.

Never send the KL or a Withings password in a chat, e-mail, GitHub issue or screenshot.

## Install Withings Bridge on Android

Use only the official Withings Bridge GitHub project. There is no confirmed Google Play listing for this app, and this guide does not promise automatic updates.

1. Open the official [Withings Bridge Releases page](https://github.com/aliense44/WithingsBridge/releases).
2. At the time of writing, the latest published release is **2.2.3**, with the APK asset `Withings.Bridge.2.2.3-debug.apk`. If the official page shows a newer release, use the latest official APK from that page. Do not use an APK from a mirror, forum or file-sharing site.
3. Download the APK to the Android phone.
4. Open the phone's **Downloads** notification or use the file manager to find the APK.
5. Tap the APK. Android may say that installation from this source is not allowed. Open the settings link shown by Android, allow installation from the browser or file manager you used, then return to the installation screen. Do not disable Google Play Protect or other security protections.
6. Confirm the installation and open Withings Bridge.

If you already have Withings Bridge installed, install the official update over the existing app. Do not uninstall the app and do not clear its data. Uninstalling or clearing data can remove local measurements, profiles and settings. If Android offers only a separate installation and you are not sure why, stop and check that you are using the intended official package.

## First-run wizard in Withings Bridge

The first-run wizard has nine steps. Only the KL key and a tested scale connection are needed for a verified setup. The other steps are optional and can be skipped and changed later.

The step names in English are **Language**, **Welcome**, **KL key**, **Scale**, **Profiles**, **Health Connect**, **Auto sync**, **Background work** and **Done**. The header shows a progress line such as `Step 1 of 9 · Language`.

### Language

1. The first screen is **Choose your language / Wybierz język**.
2. Choose **Polski** or **English**.
3. The choice is remembered and can be changed later in Settings. On Android 13 and newer it may also appear in the system per-app language settings.

### Welcome

The **Welcome** step explains that measurements stay on the phone, that Health Connect and background synchronization are optional, and that only the Withings Body Smart WBS13 is supported. The scale measures the whole body only, with no segmental arms, legs or trunk data.

### KL key

The **KL key** step has three choices:

- **I already have the KL key**
- **Get KL on a computer**
- **What is KL and why do I need it?**

If you need the Windows tool, use the **Get KL on a computer** instructions and the KL Fetcher procedure above. The Android app never asks for a Withings password and never downloads KL itself.

When you have the key:

1. Choose **I already have the KL key**.
2. Paste the 32-character key into the field labelled **Exactly 32 ASCII characters**.
3. Tap **Save and verify KL**.
4. Wait for **KL saved and verified**. If the key is rejected, check that it belongs to this scale and that it has exactly 32 ASCII characters.

The app stores the key encrypted with Android Keystore. It does not show the secret again after saving. Do not send the key to anyone.

### Scale preparation and connection test

The **Scale** step explains the two stages: switch the scale to local Bluetooth in the official Withings app, then connect from Android. Follow the Stage A procedure above first.

Then:

1. Turn Bluetooth on.
2. Grant Withings Bridge the **Nearby devices** permission when Android asks. On Android 10 or 11 the relevant permission may be called **Location**.
3. Step on the scale or press its button to wake it.
4. In Withings Bridge, tap **Detect and test the connection**.
5. Allow the app to scan, connect and discover the scale services.
6. If Android shows its own pairing dialog, follow the dialog. If it asks for a code, enter the six-digit code shown on the scale display when applicable.
7. After pairing, the app reconnects and continues the synchronization on its own.
8. Wait for the connection test to report success.

The exact system pairing dialog, code-entry behaviour and timing have not been verified on real WBS13 hardware by this project. The scale may show a `Setup failed` message afterwards; the community project describes that message as harmless, but this needs hardware verification. If pairing is rejected or times out, start the detection again and review the pairing notes.

Skipping this step does not block local history or a later scan, but the setup summary will not call the connection tested.

### Local profiles and WPP mapping

The scale sends numeric WPP identifiers, not the names displayed in the official Withings app. Withings Bridge does not infer a person from body weight or other measurement values.

Create local profiles explicitly:

1. In the profiles section, find **Local profiles**.
2. Enter a name in the field whose hint is **New profile, e.g. User 1 or your own name**.
3. Tap **Add profile**.
4. Optionally enter **Height for BMI calculation (cm, optional)** and tap **Save height**. Leaving it empty means BMI is not shown for that profile.
5. Repeat for each person who uses the scale.

Then map the numeric IDs:

1. Find the section **WPP profiles** and the instruction **Choose the target profile for the WPP ID:**.
2. Select the correct local profile.
3. If an ID is shown as unmapped, tap the button such as **Map ID to [profile]**.
4. If you want the mapping to apply to existing unassigned measurements, enable **Also apply to existing unassigned measurements** before saving.
5. Tap **Save / apply mapping**.

Do not infer identity from weight. Do not automatically assign an ambiguous measurement. **GUEST** or unknown users must remain unassigned until you identify them correctly. If you move an ID from one profile to another, read the confirmation: future measurements will go to the new profile, while previously saved measurements and consents stay as they were. Mappings are local to this phone.

### Health Connect (optional)

Health Connect is optional. You can use Withings Bridge for local history, profiles and trends without it. If you want export:

1. Open **Health Connect (optional)** in the wizard.
2. Read the status shown by the app.
3. Tap **Set up Health Connect**.
4. Grant the Android permissions requested for the supported record types.
5. Review the separate profile export consent later in the app. Android permission alone does not automatically approve a profile's records.

Health Connect is a local store on the Android device. Adding a different Google account to the phone does not create a separate Health Connect store for each person. If several local profiles export to the same phone, their measurements can coexist in the same local Health Connect environment. Do not enable export for another household member without their informed consent.

Not every measurement type is supported by Health Connect. Some values remain local only. The app and its documentation describe the supported types and limitations; do not assume that every Withings Bridge value appears in Samsung Health.

### Automatic synchronization (optional)

The **Automatic synchronization (optional)** step explains that Android may delay Bluetooth detections and that background delivery is not guaranteed. The switch is **Turn on automatic detection**. This is optional and can be changed later. Manual synchronization continues to work without it.

### Background work and battery settings (optional)

Android battery optimization can delay or stop background detection. The step **Background work (optional)** shows the current status, an **Open battery settings** button and a **Check again** button. Exempting Withings Bridge can improve the chance of background operation, but it does not guarantee synchronization.

On Samsung One UI, the app may show this path:

1. Open **Settings**.
2. Open **Battery**.
3. Open **Background usage limits**.
4. Open **Never sleeping apps** and add Withings Bridge.

Menu names differ between One UI versions and languages. This step is optional and never blocks manual synchronization.

### Summary

The **Summary** step shows the language, KL key status, scale connection status, Health Connect status, automatic sync status and battery status.

The setup is reported as verified only when the KL key is saved and verified and the scale connection was tested. If something is missing, the app says what is missing and still lets you open the app and complete it later in Settings and on the Scale tab.

Tap **Open the app** when you are ready. You can use **Skip this step** on an optional step that you have not configured, or **Skip to summary** to go directly to the summary.

## Read the first measurement

1. Make sure Bluetooth is on and Withings Bridge has the required Nearby devices or Location permission.
2. Step on the scale and stay still until the measurement finishes.
3. Open Withings Bridge, go to the Scale tab and tap **Synchronize now**. The setup test is separate and uses **Detect and test the connection**.
4. Wait for synchronization to finish. The app reads stored measurements over Bluetooth and saves them locally.
5. Open Today, Body, History or Trends to see the result.

If the app cannot read the scale, check the KL status, Bluetooth, permission and pairing state before changing anything else. Do not clear app data or reset the scale as a first response.

## Health Connect and privacy

Withings Bridge stores measurement history, profile names, WPP mappings, export choices and diagnostics locally on the phone. The project does not add analytics, advertising SDKs, a developer-operated server or cloud synchronization. Android backup is disabled by the app.

Health Connect export is separate and optional. It requires Android permissions and the relevant profile consent and record approval. Exported data goes to the local Health Connect environment on that Android device. It is not a separate store per Google account. Review the in-app privacy information and [privacy notes](PRIVACY.md).

KL Fetcher is only used during setup to retrieve the KL key. Ongoing local Bluetooth synchronization does not require KL Fetcher to remain installed or running. The Withings account login and KL retrieval do require internet access; do not assume that every part of initial setup works offline.

## Troubleshooting and FAQ

### KL Fetcher does not start

Check that you built or obtained the correct EXE from the official source. Since no ready EXE is currently published, a missing file usually means the build step did not succeed. Open the terminal output from `build_exe.bat` and look for the first error. Do not download a random EXE from a third-party site.

### Windows SmartScreen warns about an unsigned EXE

The locally built EXE is unsigned, so a warning is possible. Do not disable SmartScreen or antivirus. Verify that you built the file yourself from the official repository. If you downloaded the EXE from somewhere else, delete it and do not run it.

### Python or the build script cannot be found

Install Python 3.10 or newer from the official Python website. During installation, enable **Add python.exe to PATH** if the installer offers it. Open a new terminal window after installation, return to `tools\kl-fetcher` and double-click `build_exe.bat` again. If the script still cannot find Python, ask a technical person to check the Python installation.

### KL Fetcher rejects the account login

Check the e-mail address and password. Use the Withings account that actually has access to the scale. If the account uses only an e-mail login code or two-step verification, this tool does not support it; set a regular Withings password where possible or use another trusted way to obtain KL.

### The account requires an e-mail code or two-step verification

The tool does not bypass two-step verification and cannot complete that login method. Do not try to disable account security just to use the tool. Use an account/password method supported by the tool or obtain KL through a trusted method.

### No scale appears in KL Fetcher

Check that you signed in to the correct Withings account and that the account has access to the Body Smart WBS13. Check that the scale is a Body Smart model ID 16 and that Withings returns a valid KL. A shared family account may not have the same scale access as the owner account. If the account has no supported scale, the tool reports that none was found.

### The wrong scale appears in the list

Do not select a scale by position. Compare the name, device ID and masked MAC address with the scale you actually own. Only select the scale you intend to use.

### I do not know which device ID is correct

Use the scale name and the masked MAC address together. If you still cannot identify it, check the scale information in the official Withings app or ask someone who set up the scale. Do not guess between similar scales.

### The KL key is invalid or does not pass validation

The Android app requires exactly 32 ASCII characters. Check for missing characters, an extra space or a character from another alphabet. Use **Show KL key** and **Copy KL to clipboard** again in KL Fetcher rather than retyping from memory. If the key still fails, verify that it belongs to the selected scale.

### I cannot retrieve KL safely

Stop the setup before entering a key. Do not use a publicly posted KL, a key from an unknown person, or a workaround that disables account security. Without a valid KL the app cannot authenticate to the scale, and there is no legitimate way to bypass that requirement. Resolve account access with Withings, use another trusted method, or contact the project without secrets and ask whether another documented method exists. Do not proceed with an unverified key.

### The Android app does not detect the scale

Check that Bluetooth is on, that Withings Bridge has **Nearby devices** permission, and on Android 10 or 11 the relevant Location permission. Wake the scale by stepping on it or pressing its button, keep the phone close, and start detection again. Check that the scale was switched to local Bluetooth as described above. Do not reset the scale.

### Android does not show a pairing prompt

The prompt depends on the scale and Android behaviour. The app requests pairing only when the scale requires it. If no prompt appears, the scale may accept the connection without a prompt or may need to be woken and detected again. The exact WBS13 behaviour needs hardware verification; do not assume a prompt must always appear.

### Pairing fails or times out

Move the phone closer to the scale, wake the scale and start detection again. If Android has an old Bluetooth bond for the scale, removing that old bond in Android Bluetooth settings and trying again is a likely remedy, but this needs hardware verification. Do not reset the scale as a routine step.

### The scale records a measurement as GUEST

Fix the user assignment in the official Withings app first. Check that the correct Withings account has access and that the person is selected or recognised by the scale. A guest or ambiguous measurement stays unassigned in Withings Bridge until you explicitly identify it. Do not guess from weight.

### A measurement is assigned to the wrong local profile

Open the measurement's details and review the profile assignment and WPP source. Move the mapping only after reading the confirmation and understanding that future measurements will follow the new mapping. Previously saved measurements and their consents are not rewritten by moving the mapping. If the ID is ambiguous, leave it unassigned until you can identify it safely.

### Health Connect is unavailable or does not show a value

Health Connect may not be installed or available on the phone. The app can show an unavailable status and may direct you to Google Play. Health Connect export also requires permissions, profile consent and record eligibility. Not every measurement type is supported. Do not assume that a value missing from Samsung Health means the local Withings Bridge history is missing.

### Automatic background synchronization is delayed

Android and the phone manufacturer can delay or stop background work. Check battery restrictions and the optional background settings described above. Keep in mind that background delivery is not guaranteed. Manual synchronization remains available. Do not uninstall the app or clear its data to troubleshoot.

### I need help

You may safely provide the app version, Android version, phone model and appropriately redacted diagnostics. Never send KL, Withings passwords, health measurements, full Bluetooth addresses, database files or screenshots containing personal data. Review diagnostics before sharing and remove anything you do not want to disclose.

## Hardware verification status

The WBS13 pairing dialog, six-digit code entry, live KL Fetcher login and Windows EXE build were not verified on real hardware by this documentation change. The pairing notes mark these items as needing hardware verification. If a step looks different on your phone or scale, do not invent a workaround; check the repository documentation and report the difference without including secrets or health data.

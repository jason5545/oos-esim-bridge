# OOS eSIM Bridge

[正體中文](README.md) | English

Lets OxygenOS's stock **SIM & eSIM settings** page manage a removable eSIM card (removable eUICC, e.g. 9eSIM-style cards) sitting in a physical SIM slot.

An LSPosed module using libxposed API 102, scoped to `com.android.phone`. The backend is the system's stock eSIM manager (Google `com.google.android.euicc`). OpenEUICC is not required.

## Why

The OOS eSIM page assumes the phone has a built-in eSIM chip that SIM slot 2 gets switched to through a GPIO:

- The "eSIM" master switch on that page is actually the GPIO. While it is off, every profile below it is greyed out and can't be switched.
- Turning the master switch on makes the physical card in slot 2 disappear. If the phone has no built-in chip (for example, Chinese-market hardware running the global firmware), slot 2 ends up empty, and the page won't let you turn it back off.
- The "SIM cards" section only lists physical cards, so a slot holding a removable eSIM card shows "No SIM card".
- Delete and edit mode are also tied to the master switch.

The system can already read the profiles on a removable card through the standard `EuiccManager`/`EuiccService` APIs. The stock page just won't let you use them. This module wires the page to those standard APIs.

## Features

The removable eSIM card is detected automatically: any card in `TelephonyManager.getUiccCardsInfo()` with `isEuicc() && isRemovable()`. Only profiles on that card are handled by the module. Physical SIMs and the built-in chip keep the stock behavior.

- The profile list is no longer greyed out, and its switches change profiles directly (`EuiccManager.createForCardId(card).switchToSubscription`).
- The "SIM cards" section shows the eSIM profile that is active in that slot. The switch on that row disables the profile.
- "Add eSIM" is always shown and uses the stock download flow.
- Edit mode: the "Edit/Cancel" button shows up as usual. Deleting uses the stock confirmation and progress dialogs, and only the final step is replaced with `deleteSubscription`.
- The eSIM entry on the "Mobile network" page shows up as usual.
- When there is no built-in chip, the master switch is hidden so it can't cut off slot 2 by accident. The check is: `persist.sys.oplus.radio.esim.eid` is empty (OPLUS only stores it after reading a built-in chip's EID) and the GPIO is currently 0. If the GPIO is already 1, the switch stays visible so you can turn it back off.
- Renaming and the EID in "About device" already work on stock and need no hook.

Switching, downloading, and deleting all reuse the stock completion broadcasts, so success and failure messages are the stock screens.

## Tested on

| Item | Version |
|---|---|
| Phone | OnePlus 13 (Chinese PJZ110 hardware, flashed to global CPH2653) |
| System | OxygenOS 16.0.10.600(EX01) |
| TeleService (`com.android.phone`) | 16.30.0 |
| LSPosed | 2.2.2 (7954) |
| Root | KernelSU |
| Removable eSIM card | SGP.22 2.2.2, BPP 2.3.1 |

Tested and working: switching profiles, downloading from "Add eSIM" (Saily), renaming, EID display. Deleting has not been tested yet.

**Obfuscated names are tied to the TeleService version.** The hooked classes, fields, and methods (`b3.e`, `za.c`, `l0.a.n()`, ...) are TeleService 16.30.0's obfuscated names. The mapping is at the top of `Entry.java`. When a system update ships a new TeleService, these names will likely change and the module will fail to find them and do nothing. It won't crash the phone service, and the stock page keeps working. Re-check the names with `dexdump` and update them.

## Install

1. Download the APK from Releases and install it.
2. In LSPosed, enable "OOS eSIM 橋接" and tick `com.android.phone` in its scope.
3. Restart the phone service so the module loads (both SIMs drop for about 10 seconds):

   ```sh
   adb shell su -c 'kill $(pidof com.android.phone)'
   ```

   Or just reboot.
4. The system eSIM backend should be the stock Google eSIM manager. To check:

   ```sh
   adb shell dumpsys econtroller | grep mSelectedComponent
   # should be com.android.euicc.service.EuiccServiceImpl
   ```

## If you use OpenEUICC

You don't need it. But if you have privileged OpenEUICC installed as the system backend, the module can also hook `im.angry.openeuicc` (tick it in the scope too). OpenEUICC's `shouldIgnoreSlot` skips every removable card whenever the system reports a non-removable eUICC. When the firmware reports a built-in chip that doesn't exist, every system request for the removable card fails. The module changes it to skip only slots that aren't eUICCs. The installed build is obfuscated, so the method is found by its signature, not by a hard-coded name.

## Recovering slot 2 after it was switched to the built-in chip

If the master switch got turned on, the physical card in slot 2 disappeared, and the page won't turn it off, you can make the OPLUS framework run its full turn-off sequence itself, without rebooting:

```sh
# First make the HAL GPIO match the current state (the controller returns early if the requested value equals the current one)
adb shell su -c 'service call vendor.oplus.hardware.esim.IOplusEsim/default 3 i32 1'
# Then ask the framework to turn it off: UIM power down, GPIO 0, modem config, UIM power up
adb shell su -c 'service call oplus_telephony_ext 26 i32 0'
```

`IOplusEsim` transaction codes: 1 `getEsimGpio`, 3 `setEsimGpio(int)`, 4 `setHotswap`, 5 `setUimPower(int)`. `setUimPower` cuts power to the card, so don't call it carelessly. Code 26 on `oplus_telephony_ext` is `changeEsimStatus(int)`. These codes are from OxygenOS 16.0.10.600. Calling `setEsimGpio(0)` alone is not enough, because the modem still remembers slot 2 as eSIM.

## Build

No Gradle. You need the Android SDK (build-tools 37.0.0, platform android-36) and JDK 17 or later:

```sh
./build.sh            # produces out/esim_bridge.apk
```

`build.sh` downloads libxposed API 102 from Maven Central (compile-only, not packed into the APK) and signs with `~/.android/debug.keystore`. Set the `KEYSTORE` environment variable to use a different key.

## Files

- `src/dev/op13/esimbridge/Entry.java`: all hooks, with the obfuscated-name mapping at the top.
- `meta/META-INF/xposed/`: libxposed `module.prop`, `scope.list`, `java_init.list`.
- `AndroidManifest.xml`, `res/`: module name and description.
- `build.sh`: build script.

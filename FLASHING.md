# Install LineageOS Enhanced

For the Nothing Phone (3a) and Phone (3a) Pro, both `asteroids`. This is an unofficial build. Flash it at your own risk.

> [!WARNING]
> - A first install **erases everything** on the phone. Back up first, and copy the backup off the phone.
> - The bootloader has to be **unlocked** already. Unlocking also erases the phone.
> - **Never relock the bootloader** with this ROM installed. The phone may not start again.
> - The ZIP also updates the phone's firmware.
> - Charge the phone to at least 50%.

## What you need

1. A computer and a USB cable that carries data.
2. Google's [Platform-Tools](https://developer.android.com/tools/releases/platform-tools), for `adb` and `fastboot`. On Windows you can also run `winget install -e --id Google.PlatformTools`. Old "minimal ADB" packages do not work well with this phone.
3. These files from the [latest release](https://github.com/sameer745288/Lineage_Enhanced/releases/latest), all in one folder:

| File | First install | Update |
| --- | --- | --- |
| `lineage-24.0-<date>-UNOFFICIAL-asteroids.zip` | Yes | Yes |
| `recovery.img` | Yes | No |
| `super_empty.img` | Yes | No |
| `SHA256SUMS` | To check the downloads | To check the downloads |

You do not need `boot.img`, `init_boot.img`, `vendor_boot.img` or `dtbo.img`. The ZIP contains them.

Open a terminal in that folder and check the files. On Linux:

```bash
sha256sum -c SHA256SUMS
```

On Windows, run `certutil -hashfile <file> SHA256` and compare the result with `SHA256SUMS`. Download a file again if it does not match.

Then pick one:

- [First install](#first-install), from Nothing OS or another ROM
- [Update](#update), from an earlier LineageOS Enhanced release

## First install

### 1. Start fastbootd

Turn on USB debugging, connect the phone, and run:

```bash
adb reboot bootloader
fastboot reboot fastboot
```

Without USB debugging, turn the phone off and hold **Volume down + Power** to get to the bootloader. Then run only the second command.

The phone has to show **fastbootd** at the top of the screen. If `fastboot devices` lists nothing on Windows, install Google's USB driver.

### 2. Install the recovery

```bash
fastboot flash recovery recovery.img
fastboot reboot bootloader
fastboot reboot fastboot
```

Wait until the phone shows **fastbootd** again. It now runs from the new recovery.

### 3. Clear the old system

```bash
fastboot wipe-super super_empty.img
```

> [!IMPORTANT]
> From here the phone has no system until step 4 is done. Do not stop in between. If something goes wrong, the recovery still works, so you can start again from step 4.

### 4. Install the ROM

```bash
fastboot reboot recovery
```

On the phone, select **Apply update**, then **Apply from ADB**. On the computer:

```bash
adb sideload lineage-24.0-<date>-UNOFFICIAL-asteroids.zip
```

If the recovery asks to install additional packages, select **No**. Google apps are already included, so do not flash another GApps package.

### 5. Format data

Go back to the main menu and select **Factory reset**, then **Format data/factory reset**, and confirm. The phone does not start correctly without this step.

### 6. Start the phone

Select **Reboot system now**. The first start takes longer than usual, and apps can feel slow for a while after it.

## Update

Your apps and data stay. Make a backup anyway.

1. Read the release notes. If they ask for a clean flash, follow [First install](#first-install) instead.
2. Start the recovery:

   ```bash
   adb reboot recovery
   ```

   Or turn the phone off and hold **Volume up + Power**.
3. Select **Apply update**, then **Apply from ADB**, and run:

   ```bash
   adb sideload lineage-24.0-<date>-UNOFFICIAL-asteroids.zip
   ```

4. If the recovery asks to install additional packages, select **No**.
5. **Do not format data.** Select **Reboot system now**.

## Common questions

| What you see | What it means |
| --- | --- |
| `adb sideload` stops at about 47% on the computer | Normal. The phone is still installing, so wait for its screen |
| The phone says `Install completed with status 0` | The installation worked |
| A message about `/metadata/ota` | Harmless |
| The recovery says the signature does not match | You are in another ROM's recovery. Do step 2 of the first install. If you already use the recovery from this release, the ZIP is damaged or not from here, so do not install it |
| The phone returns to the recovery after installing | Data was not formatted. Do step 5 of the first install |
| `fastboot` says a partition does not exist or is not allowed | The phone is in the bootloader, not in fastbootd. Run `fastboot reboot fastboot` |

If you want root, start the phone normally once before you install it.

## Help

Ask in the [Telegram group](https://t.me/NothingPhone3a). Say which phone you have, which step failed, and the exact message.

The order of these steps follows the [PixelOS guide for this phone](https://github.com/NayanChavare/PixelOS-Asteroids/blob/17/FLASHING_INSTRUCTIONS.md) by Nayan Chavare.

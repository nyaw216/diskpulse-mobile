# DiskPulse for Android

**See what is filling up your phone, then delete what you don't need without worrying about a mistake.**

[![Download for Android](docs/images/download.svg)](https://github.com/nyaw216/diskpulse-mobile/releases/latest/download/DiskPulse.apk)

Android 11 or later · 3 MB · Free, no ads, no account · No internet permission

[Bahasa Indonesia](README.id.md) · [How to install](#install) · [All versions](https://github.com/nyaw216/diskpulse-mobile/releases) · [Windows version](https://github.com/nyaw216/diskpulse-desktop)

![Three DiskPulse screens: how much can be cleaned up, the phone's storage as colored boxes, and all videos from the largest down](docs/images/en/hero.png)

*Screenshots on this page use sample data.*

## Is this for you?

**Yes, if:**

- Your phone says storage is full and you don't know what is using it.
- You want to clean up but worry that photos or chats will go with it.
- Videos have piled up, WhatsApp has grown huge, or you have the same photo many times over.
- You would rather not give a cleaner app internet access along with your files.

**No, if:**

- You use an iPhone, or Android 10 or earlier.
- You want a RAM booster, a phone cooler, or an antivirus. Android manages memory on its own, and forcing it makes phones slower.
- You want cleaning that runs on a schedule. DiskPulse only deletes when you ask it to.

## What you can do

### Clean up

Open the app and see how much can go. The safe items are already ticked: cache (temporary files apps make again), failed downloads, and installer files for apps you already have. Items with a consequence, such as old chat backups, are left for you to decide. You always see the exact list before anything is deleted.

### Storage

Your whole phone as colored boxes: the bigger the box, the more space it uses. Open any folder, look at its photos and videos, and delete from there.

![Storage as colored boxes, the contents of one folder, and the delete sheet with a choice between the trash and permanent](docs/images/en/disk.png)

### My files

Nothing is ticked until you tick it. Hold one picture and drag to select many at once, or tick a whole month.

**Lots of photos? Just swipe.** Left to delete, right to keep, one picture at a time. Swiping left only marks a photo, and nothing is deleted until you confirm at the end. Photos you keep aren’t asked about again, so you can stop and continue whenever you like.

| Tab | What it shows |
| --- | --- |
| All videos, All photos | Sort by size, date, or name. Watch or view before you delete |
| All documents | Every PDF, Word, Excel, and text file in one place, with where it is. Tap to open it first |
| Large files | Files over 100 MB |
| WhatsApp | Copies of the videos, photos, and documents you sent, and the ones you received. Your messages are not touched |
| Similar shots | Photos, videos, and screen recordings of the same moment. DiskPulse marks the one worth keeping, and you can compare them |
| Duplicates | Files that are exactly the same. One copy always stays |
| Old downloads | Archives you already extracted, old installers, and forgotten downloads |

![Swiping to delete or keep, similar shots with the best one marked, and WhatsApp contents](docs/images/en/files.png)

### Apps, Speed up, and History

- **Apps:** the real size of each app and when you last opened it, with an Uninstall button on every row.
- **Speed up:** the one main reason your phone feels slow, and one button to deal with it. If an app is stuck, it takes you straight to that app’s Force stop button.
- **History:** everything you have deleted from here. Items in the trash can be restored for 30 days.

![Apps by size, the Speed up page, and History](docs/images/en/more.png)

SD cards and USB drives work too. There is a light and a dark theme, English and Indonesian, and an optional reminder when storage is almost full.

## What it never touches

- **Your photos, videos, and documents,** unless you choose to delete them yourself.
- **Your WhatsApp messages,** and the latest chat backup.
- **Folders you lock** in Settings.
- **Data inside other apps.** Android doesn't allow it, and DiskPulse doesn't look for a way around that.

## Install

DiskPulse is not on the Play Store, so Android will ask you a few questions. That is normal for any app from outside the Play Store. The wording varies a little between phone brands.

1. **Open this page on your phone** and tap **Download for Android** above.
2. **Your browser warns** that the file might be harmful. Choose **Download anyway**.
3. **Open the file.** If asked, allow your browser to install apps. On OPPO, realme, and OnePlus phones, choose **Package installer**, not App Market.
4. **Play Protect offers a scan.** Tap **Scan app**, wait, then install.
5. **Open DiskPulse,** tap **Start checking**, and turn on **All files access**.

Want to check the file first? Compare its SHA-256 with the one on the [releases page](https://github.com/nyaw216/diskpulse-mobile/releases).

<details>
<summary><b>Optional: see the size of each app</b></summary>

Android asks for **Usage access** for this. Because DiskPulse comes from outside the Play Store, the switch is locked at first. In this order:

1. In DiskPulse, open **Apps** and follow the button to the Usage access page.
2. Tap **DiskPulse** once. A message says access was denied. That is expected.
3. Open **App info** for DiskPulse, tap **⋮** at the top right, then **Allow restricted settings**.
4. Go back to Usage access and turn it on.

The app has an illustrated guide for this. Everything else works without it.

</details>

**Uninstall:** press and hold the icon, then Uninstall. Its settings and history go with it. Files in Android's trash stay there for up to 30 days.

## Questions

**Why does it need access to all files?** Without it, Android only shows photos and videos, so downloads, documents, and WhatsApp files stay hidden. DiskPulse has no internet permission, so it can't send anything anywhere. You can check this in App info, under Permissions.

**Why didn't my free space go up after deleting?** Files moved to the trash still take up space for 30 days, so you can restore them. To free the space right away, choose **Delete permanently** or empty the trash from the Clean up page.

**Why do I have to clear some cache app by app?** Android only lets part of the cache be cleared in one go. The rest is cleared from each app's own page, and DiskPulse takes you there, starting with the largest.

**Why does the cache come back?** Apps make it again as you use them. Space that stays free comes from videos, large files, and apps you no longer use.

**If I delete WhatsApp files, do I lose my chats?** No. The messages stay, but the photo or video can no longer be opened from that chat.

**My photos are in Google Photos. Is it safe to delete them?** Be careful: photos deleted from the phone can also disappear from Google Photos. DiskPulse reminds you, but it can't tell which ones are backed up.

**How fast is it?** On an Android 17 emulator with 30,000 files, the full result appears 2.5 seconds after you tap the icon.

## Privacy

No internet permission, no ads, no trackers, no account. Settings and history stay on your phone and are left out of cloud backups. DiskPulse also never asks for the accessibility permission, which could let an app read your screen.

## For developers

Kotlin and Jetpack Compose, with no third-party libraries beyond AndroidX and kotlinx.coroutines. The `core` module holds pure logic that is tested on a normal computer; `app` holds the interface and everything that touches Android. See the [spec](docs/SPEC.md) (in Indonesian).

<details>
<summary>How deletion is guarded</summary>

- Every deletion goes through one guard: only inside the storage that was checked, never through links, and never in a locked folder.
- Each file's size and modified time are read again right before it is deleted. If either changed since the check, the file is skipped.
- What will be deleted is written to the history before it starts, so the report stays correct even if the app is closed halfway.
- Deleting a set of duplicates always leaves one copy.

</details>

<details>
<summary>Build and test from source</summary>

You need JDK 21 and Android SDK 37.

```bash
./gradlew :core:test           # logic, no phone needed
./gradlew :app:assembleDebug   # an APK to try
./gradlew :app:lintDebug       # a missing translation fails the build
```

Sample data, **for emulators only**:

```bash
python scripts/seed.py emulator-5554 --profile full
```

For a release build, create `keystore.properties` with `storeFile`, `storePassword`, `keyAlias`, and `keyPassword`. Without it, the release APK is signed with the debug key.

</details>

Licenses of the components used are listed in the app, under Settings.

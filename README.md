# DiskPulse for Android

**See what is filling up your phone, then delete what you don't need without worrying about a mistake.**

[![Download for Android](docs/images/download.svg)](https://github.com/nyaw216/diskpulse-mobile/releases/latest/download/DiskPulse.apk)

Android 11 or later · 3 MB · Free, no ads, no account · No internet permission

[Bahasa Indonesia](README.id.md) · [How to install](#install) · [All versions](https://github.com/nyaw216/diskpulse-mobile/releases) · [Windows version](https://github.com/nyaw216/diskpulse-desktop)

![Three DiskPulse screens: how much can be cleaned up, what fills the phone from largest to smallest, and My files with the most useful groups first](docs/images/en/hero.png)

*Screenshots on this page use sample data.*

## Is this for you?

**Yes, if:**

- Your phone says storage is full and you don't know what is using it.
- You want to clean up but worry that photos or chats will go with it.
- Videos have piled up, WhatsApp has grown huge, or you have the same photo many times over.
- You would rather not give a cleaner app internet access along with your files.

**No, if:**

- You use an iPhone, or Android 10 or earlier.
- You want an antivirus, a phone cooler, or a booster that promises a faster phone. DiskPulse can stop apps that are busy in the background, and it tells you plainly what that changes.
- You want cleaning that runs on a schedule. DiskPulse only deletes when you ask it to.

## What you can do

### Clean up

Open the app and see how much can go. The safe items are already ticked: failed downloads, installer files for apps you already have, and cache (temporary files that apps make again). The cache of every app is cleared from here in one tap, without going through Settings. Items with a consequence, such as old chat backups, are left for you to decide. You always see the exact list before anything is deleted.

### Storage

What fills your phone, from largest to smallest. One bar shows the whole phone, and every row below has its own bar: the longer it is, the more space it takes. Tap a row to go inside, look at the photos and videos, and tick what you don't need. Anything that can't be deleted sits at the bottom with a lock, and tapping it tells you why.

![What fills the phone from largest to smallest, the inside of one folder, and the delete sheet with a choice between the trash and permanent](docs/images/en/disk.png)

### My files

The groups that free up the most come first, under **Start here**. Nothing is ticked until you tick it. Your selection stays when you move from one group to another, so you can pick from several places, look over the full list, and delete everything at once.

| Start here | What it shows |
| --- | --- |
| Duplicates | Files that are exactly the same. One copy always stays |
| Similar photos and videos | Shots and recordings of the same moment. DiskPulse marks the one worth keeping, and you can compare them |
| Sent on WhatsApp | Copies WhatsApp made when you sent photos, videos, and documents. The original is usually still in your gallery |
| Old downloads | Archives you already extracted, old installers, and forgotten downloads |
| Large files | Files over 100 MB |

Below that are all your videos, photos, documents, and WhatsApp media. Sort them, watch or open them first, or tick a whole month. Know the name already? The search icon at the top looks through every file at once.

**Lots of photos? Just swipe.** Left to delete, right to keep, one picture at a time. Swiping left only selects a photo, and nothing is deleted until you confirm. Stop and continue whenever you like, or start over.

![Swiping to delete or keep, similar photos with the best one marked, and the full list of everything selected](docs/images/en/files.png)

### Apps, Speed up, Trash, and History

- **Apps:** the real size of each app and when you last opened it, with an Uninstall button on every row.
- **Speed up:** the one main reason your phone feels slow, which apps are working in the background, and one button to stop them. Chat, alarm, and VPN apps are left alone unless you tick them.
- **Trash:** every file in your phone's trash, including the ones you threw away in your gallery. Tap a photo, video, or document to look at it first. For 30 days, tap the arrow to restore a file. Open it from ⋮ or My files.
- **History:** everything you have deleted from here. Restore it all at once while it is still in the trash, or clear the list whenever you like.

![Apps by size, the Speed up page, and History](docs/images/en/more.png)

SD cards and USB drives work too. There is a light and a dark theme, English and Indonesian, and an optional reminder when storage is almost full.

## What it never touches

- **Your photos, videos, and documents,** unless you choose to delete them yourself.
- **Your WhatsApp messages,** and the latest chat backup.
- **Folders you lock** in Settings.
- **What is inside other apps,** such as logins, chats, and their settings. Only the cache is cleared, and Android itself deletes it.

## Install

DiskPulse is not on the Play Store, so Android will ask you a few questions. That is normal for any app from outside the Play Store. The wording varies a little between phone brands.

1. **Open this page on your phone** and tap **Download for Android** above.
2. **Your browser warns** that the file might be harmful. Choose **Download anyway**.
3. **Open the file.** If asked, allow your browser to install apps. On OPPO, realme, and OnePlus phones, choose **Package installer**, not App Market.
4. **Play Protect offers a scan.** Tap **Scan app**, wait, then install.
5. **Open DiskPulse.** A short guide shows what each page is for. Then turn on **All files access**.

Want to check the file first? Compare its SHA-256 with the one on the [releases page](https://github.com/nyaw216/diskpulse-mobile/releases). Every version is signed with the same certificate, whose SHA-256 is:

```
43589f9fe297544eaba6c01d85a1f12b0d15d8d36cc8c54655fbbcde7135bca4
```

<details>
<summary><b>Optional: see the size of each app</b></summary>

Android asks for **Usage access** for this. It also lets **Speed up** see which apps are busy in the background. Clearing cache does not need it.

In DiskPulse, open **Apps** and tap **Allow**. Since Android 15, this permission is locked at first for apps from outside the Play Store. DiskPulse opens the three pages for you, one after another:

1. **Tap the switch.** Android refuses. That is expected, and the next step only appears after it. Then go back.
2. **Tap ⋮ at the top right**, then **Allow restricted settings**. Your phone may ask for your fingerprint or PIN. Then go back.
3. **Turn on the switch.** The page closes by itself.

</details>

**Uninstall:** press and hold the icon, then Uninstall. Its settings and history go with it. Files in Android's trash stay there for up to 30 days.

## Questions

**Why does it need access to all files?** Without it, Android only shows photos and videos, so downloads, documents, and WhatsApp files stay hidden. DiskPulse has no internet permission, so it can't send anything anywhere. You can check this in App info, under Permissions.

**Why didn't my free space go up after deleting?** Files moved to the trash still take up space for 30 days, so you can restore them. To free the space right away, choose **Delete permanently** or empty the trash from the Clean up page. If it was permanent and the space still isn't back, another app, such as your gallery, usually still has the file open. The space follows by itself.

**Why is some cache left after cleaning?** Apps start making it again right away, so it never stays at zero. If a lot is still left, **Cache by app** appears: tick the apps, and DiskPulse opens their pages one after another. You only tap one button, and each page closes by itself.

**Why does the cache come back?** Apps make it again as you use them. Space that stays free comes from videos, large files, and apps you no longer use.

**Does stopping apps do any harm?** No data is lost. A stopped app sends no notifications until you open it again, which is why chat and alarm apps are not ticked. Android also restarts some apps by itself. Since Android 14, Google requires you to tap **Force stop** yourself. DiskPulse opens those pages one after another, and each one closes by itself once you tap the button.

**If I delete WhatsApp files, do I lose my chats?** No. The messages stay, but the photo or video can no longer be opened from that chat.

**My photos are in Google Photos. Is it safe to delete them?** Be careful: photos deleted from the phone can also disappear from Google Photos. DiskPulse reminds you, but it can't tell which ones are backed up.

**How fast is it?** On an Android 17 emulator with 25,000 photos, the full result appears less than 3 seconds after you tap the icon.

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
<summary>How the cache of other apps is cleared</summary>

- An ordinary app can't open another app's folders. DiskPulse asks for space with `StorageManager.allocateBytes`, and Android clears app caches until there is enough.
- Android always holds part of the cache back. So free space is borrowed for a moment with one temporary file in DiskPulse's own cache folder. Android counts it as the part it holds back, and releases the cache of every other app. The amount is kept small enough that your phone doesn't warn about full storage, and the space is returned right away. That file has no name, so the space comes back by itself even if the app dies halfway.
- Example on an OPPO Find X9: 6.38 GB freed in about 30 seconds, with one tap.
- The reported amount is the measured difference in free space, never an estimate.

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

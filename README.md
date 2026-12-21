# Outage Alert

## Build the APK with Android Studio
1. Unzip, then File > Open > select the OutageAlert folder. Let it sync (accept any SDK download).
2. Build > Build APK(s). The file is app/build/outputs/apk/debug/app-debug.apk
3. Copy it to the phone, open it, and allow installing from that source.

## Or build it on GitHub (no Android Studio)
1. Create a repository and upload the contents of the OutageAlert folder.
2. The .github folder is hidden and may be skipped. If so, use Add file > Create new file,
   name it .github/workflows/build.yml and paste the contents of that file.
3. Actions tab > Build APK > latest run > download "OutageAlert-apk" and unzip it.

## First run
- Allow notifications.
- Areas tab: choose the website, type 3 letters, pick or finish the name, tap + Add.
- Settings tab: set the evening time, switch the morning check on or off, and open Battery to set the app to unrestricted.
- Alerts tab: tap Check now (or pull down) to test.
- Do not "Force stop" the app; that cancels the daily checks until you open it again.

# TSS Work — Android business app

Daily work tracker for a service business: Job numbers, Complaint numbers, folders
(projects), notes, reminders with sound, Google Calendar entries, staff login with
admin/staff access, attendance, and Daily / Weekly / Monthly reports in
Excel (CSV), PDF and Text.

## Features

| Area | What it does |
|---|---|
| Users & access | First run creates an admin. Admin adds staff with a PIN. Admin sees all work and can delete. Staff see only work assigned to them. |
| Jobs & complaints | Auto-numbered (JOB-0001, CMP-0001) or your own number. Customer, description, folder, assignee, status. |
| Folders / projects | Group work into folders; filter by folder. |
| Libraries | Work tab filters: **Daily**, **Pending**, **Done**, **All**; plus Jobs / Complaints / search. |
| Notes | Any number of notes per job or complaint, with author and time. |
| Reminders | Due date and time → alarm notification with the default sound and vibration (high-priority channel). Re-armed after phone restart. |
| Calendar | Meetings and reminders list. Items with a date are also written to the device calendar; if a Google account is on the phone, they sync to Google Calendar. |
| Attendance | Check in / check out per person per day, with hours. Staff see only their own row. |
| Reports | Daily (today), Weekly (last 7 days), Monthly (this month). Export as Excel (CSV), PDF or Text, then share via the Android share sheet. |

## Build it

1. Install **Android Studio** (Koala or newer). It includes the Android SDK.
2. Open the `BizWork` folder. Let Gradle sync. Android Studio creates the Gradle wrapper automatically.
3. Run on a phone (Android 8.0 or newer) with **Run ▶**, or **Build → Build APK(s)** for an installable `.apk`.
4. On first launch, allow **Notifications** and **Calendar** when asked.
5. Android 12+: if reminders arrive late, allow "Alarms & reminders" for the app in phone settings.

## Notes and limits

- **Excel:** reports are CSV files with a UTF-8 BOM, so they open directly in Excel. A native `.xlsx` needs an extra library (Apache POI) that is heavy on Android; can be added later.
- **Google Calendar:** uses the calendar provider on the phone, so the Google account must be added to the phone (Settings → Accounts) and its calendar sync turned on. No Google Cloud OAuth setup is needed.
- **PIN:** stored as a SHA-256 hash on the phone. This is a local app, not a cloud service. Data is local only; there is no sync between phones.
- **Hindi / Devanagari text** in PDFs uses the default font and may not render; English and numbers are fine. Text and CSV exports keep Unicode.
- **Backup:** data lives in the app database (`bizwork.db`). Use Reports → CSV as a backup for now.
- Not included yet: photo attachments, invoices/billing, multi-phone sync, cloud backup.

## Project layout

```
app/src/main/java/com/tss/bizwork/
  Models.kt      Room entities, DAO and database
  Util.kt        PIN hashing, date/number helpers
  Reminders.kt   Notifications, alarm scheduler, device-calendar sync, receivers
  Export.kt      Period ranges, CSV / Text / PDF writers, share
  AppVm.kt       ViewModel: login, work, notes, attendance, export
  MainActivity.kt  Compose screens: login, Home, Work, Calendar, Attendance, Reports, work detail
```

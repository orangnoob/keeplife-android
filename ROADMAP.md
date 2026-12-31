# KeepLife Roadmap to v1.0.0

## Current development and versioning
- Development build version: `0.3.0-dev`.
- Release builds derive `versionName` and release tag from the same `vX.Y.Z` Git tag; branch/PR/manual builds produce preview artifacts only.
- CI assigns an increasing `versionCode` from the monotonically increasing GitHub Actions workflow run number.
- Settings displays the generated Android `BuildConfig.VERSION_NAME`, avoiding a separately hardcoded label.
- GitHub Release publication remains tag-triggered. The next APK release is intentionally deferred until the implementation is ready; no new release tag is created by this change.
- Current preview APK signing still uses the debug key. Production signing remains a separate P0.8 task.

This roadmap tracks the work required for a stable Android release. Features are not considered complete until implementation, automated build, and device testing are complete.

## Release milestones

### v0.2.0 — Feature Completion
- [x] ZIP backup/restore foundation for database, photos, and voice recordings
- [x] Preserve compatibility with legacy JSON backups
- [x] Add ZIP metadata (format, creation timestamp, entry count), duplicate/path checks, archive entry and 100 MB limits, and required-media validation
- [x] Stage restored media and remove newly written files if database import fails; validate imported records before replacing database content
- [ ] Verify ZIP restore validation, transactional safety, backup size/date display, and media integrity on device
- [x] Initial reminder scheduling, recurrence, snooze/dismiss, reboot, and timezone rescheduling implementation (device/permission QA pending)
- [x] Add user-selectable notification sound using Android ringtone picker and versioned notification channels
- [x] Add Habit-specific reminder controls with start date, alarm time, and daily/weekly/monthly recurrence wiring
- [ ] Verify Habit reminder recurrence, completion interactions, snooze, notification permissions, and exact-alarm behavior on devices
- [x] Habit completion history persisted in SQLite; backup/restore includes history; daily/weekly/monthly frequency options; streak, 30-day completion summary, and seven-day activity bar chart (period-based streak/statistics QA pending)
- [x] Add navigable monthly habit history calendar with date toggle and history list (weekly/monthly target and timezone QA pending)
- [x] Initial visual month calendar, month navigation, date picker, agenda indicators, day/week views, and category filters (build/device QA pending)
- [x] Validate imported entry kinds, titles, dates, reminder times, recurrence values, and habit-log dates before database replacement
- [x] Add delete confirmation and remove deleted voice/photo memo files
- [x] Validate existing voice/photo memo files before saving edits; preserve managed media paths instead of exposing them as editable description text
- [ ] Complete recurring-reminder edge cases and full device QA; duplicate-entry prevention and database save error handling are implemented

### v0.5.0 — UI/UX Improvement
- [x] First Home dashboard redesign: productivity summary, compact metrics, focus tasks, and Library shortcut
- [x] First Settings redesign: grouped cards for theme, backup/restore, notifications, and app information
- [x] Persist light/dark theme preference across app restarts
- [x] Implement Library category navigation cards with icons, item counts, and selected-category state
- [ ] Extract reusable visual components and refine category navigation behavior
- [ ] Standardize spacing, typography, colors, and component shapes across feature screens
- [x] Add reusable LoadingState and ErrorState components; apply them to national-holiday loading, failure, and empty results
- [ ] Extend consistent empty, loading, and error states across all feature screens
- [x] Cache national holiday data locally by country and year; display cached results and last-sync time when offline
- [x] Align calendar weekday labels with the device locale's first day of week
- [ ] Accessibility and small-screen layout review
- [ ] Performance profiling and navigation smoothness
- Note: UI changes are implementation-in-progress; completion requires CI and real-device verification.

### v0.8.0 — Beta Testing
- [ ] Regression test for every feature
- [ ] Offline and low-storage testing
- [ ] Database migration and backup/restore testing
- [ ] Android version/device compatibility testing
- [ ] Resolve all critical and high-severity defects

### v1.0.0 — Stable Release
- [ ] Production keystore and release signing
- [ ] Verify update/install behavior and APK signature
- [ ] Final QA sign-off
- [ ] README, privacy/data handling notes, and release notes
- [ ] Publish stable v1.0.0 APK

## Implementation rules
1. Commit incremental changes directly to `main`, as agreed for this repository.
2. Every feature change must pass GitHub Actions before continuing.
3. Do not mark a feature complete based only on compilation; verify behavior on a real Android device.
4. Keep user data local by default. Clearly disclose any network-dependent feature.
5. Never commit signing keys, passwords, or other secrets.

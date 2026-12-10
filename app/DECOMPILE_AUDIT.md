# Decompile → CleanApp/app audit

Scope: compare the application's decompiled screen and dialog code, XML layout, resources, navigation, permissions, scan data, selection, delete, loading, empty and error states. Mark a row complete only after checking its behavior and recording any fix. Do not edit B9 modules or About, Settings, Policy screens.

Legend: `[ ]` pending, `[x]` checked. Shared Kotlin implementations may cover several decompiled classes.

## Main and fragments

- [x] MainActivity — tabs, back dialog, navigation, `activity_main.xml`; four tabs and containers map to port, visual rendering not device-tested.
- [x] HomeFragment — storage, junk scan, shortcuts, permission flow, `fragment_home.xml`; gate and refresh aligned with source.
- [x] CleanupFragment — entries, counts, scan navigation, permission flow, `fragment_cleanup.xml`; continues pending action after grant per source.
- [x] ToolsFragment — entries, connectivity, usage access, `fragment_tools.xml`; gate and network dialog aligned with source.
- [x] ChannelFragment — app-only sample fragment; no decompiled counterpart and no reachable navigation from MainActivity or MainPagerAdapter.
- [x] PermissionActivity — two required rows, request/resume flow and looping folder animation checked against source; device run tracked in final verification.
- [x] SettingsFragment — reviewed routing to language, sharing, rating, feedback and About; protected, unchanged.
- [x] SettingActivity — decompiled standalone Settings activity has no direct app counterpart or internal call site; protected, unchanged.
- [x] AboutActivity — reviewed About → Policy route; protected, unchanged.
- [x] PolicyActivity — reviewed manifest registration and About route; protected, unchanged.

## Junk cleanup

- [x] TrashCleanupActivity — scan, categories, selection, deletion, back, `activity_trash_cleanup.xml`; toolbar Back fixed to match in-progress guard.
- [x] CleanupFinishedActivity — freed size, suggestions, navigation, `activity_cleanup_finished.xml`; mapped to shared scan destinations and permission gate.

## Files and photos

- [x] FeatureScanActivity — shared scan state, source minimum timing, art assets, motion and in-progress Back behavior checked; motion is simplified from source and device rendering remains unverified.
- [x] LargeScanActivity — large file threshold, traversal, count and 3 s scan duration map to source; shared art tracked under FeatureScanActivity.
- [x] DuplicateScanActivity — hash grouping, count and 4.2 s scan duration map to source; shared art tracked under FeatureScanActivity.
- [x] SimilarScanActivity — perceptual hash grouping, count and 2 s scan duration map to source; shared art tracked under FeatureScanActivity.
- [x] ScreenshotScanActivity — folder/name/extension classification, date grouping, count and 2 s duration map to source; shared art tracked under FeatureScanActivity.
- [x] FileListActivity — shared list, selection and deletion, `activity_file_list.xml`; row and group selection now map to source.
- [x] LargeFilesActivity — filters, selection and file deletion; single group header and filter-sensitive selection now map to source.
- [x] DuplicateFilesActivity — grouping, selection and file deletion; separate selection header per duplicate group now maps to source.
- [x] SimilarPhotosActivity — ranked groups, per-group and global selection, deletion, count footer and `activity_similar_photos.xml` checked against source.
- [x] ScreenshotsActivity — date grouping, per-group selection, deletion and count footer checked against source; shared photo-list implementation.
- [x] FeatureDeletedActivity — Done opens recommendations when source extra exists, otherwise returns to Main; back returns to Main.
- [x] FeatureResultActivity — suggestions and permission flow, `activity_feature_result.xml`; mapped to shared destinations and permission gate. Hero animation still tracked with shared art verification.

## Optimizer and apps

- [x] OptimizerScanActivity — photo/video source switch, count and 2 s duration map to source; shared art tracked under FeatureScanActivity.
- [x] OptimizerSelectActivity — source bucket bounds, date groups, group/global selection, compression and deletion checked against source; list presentation differs from source grid.
- [x] OptimizerCompressActivity — resolution, quality, save mode, item exclusion, selected size and preview navigation checked against source; preview presentation differs from source pager.
- [x] OptimizerPreviewActivity — photo estimate encodes in memory; video estimate measures audio samples and applies source target size/bitrate formula. Runtime validation tracked below.
- [x] OptimizerViewerActivity — photo/video preview, play/pause, seek and playback progress now map to source controls.
- [x] OptimizerInfoActivity — size, resolution, duration, type, path, date and viewer action map to source; duration/date formatting corrected.
- [x] RarelyUsedScanActivity — 30-day usage scan, count and 4.5 s duration map to source; shared art tracked under FeatureScanActivity.
- [x] RarelyUsedAppsActivity — usage list and app action; row now opens app details like decompile rather than launching uninstall directly.

## Tools

- [x] NetworkSpeedActivity — ping/download/upload endpoints, three streams, test stages, retry and result values map to source; device performance untested.
- [x] WifiSecurityActivity — Internet, encryption, SSL, DNS probes and safe/risk/danger result map to source endpoints and timeouts.
- [x] ActivityMonitorScanActivity — usage event sessions, 3 s launch gap, count and 4.2 s duration map to source; shared art tracked under FeatureScanActivity.
- [x] ActivityMonitorAppsActivity — count, last launch, foreground duration, launches and app details action now map to source.
- [x] StoreCheckScanActivity — installed app/store probe, ignored packages, count and 4.5 s duration map to source; shared art tracked under FeatureScanActivity.
- [x] StoreCheckAppsActivity — list, ignore persistence, installed-app refresh and details action map to source.

## Dialogs and support flows

- [x] DeleteConfirmDialog — file/photo/optimizer delete flows now use the app's custom DeleteDialog with source confirmation copy and actions.
- [x] ExitAppDialog — cancel dismisses; exit callback dismisses then finishes MainActivity.
- [x] NoInternetDialog — added dedicated layout and Settings action to app; used from ToolsFragment.
- [x] PermissionDialog and FeaturePermissionGate — storage/usage dialog row, request, refresh and per-screen continuation now mapped to source.
- [x] RatingDialog — rating artwork, low-rating feedback and high-rating store action map to app dialog.
- [x] PermissionDenyDialog — app-only legacy dialog; no call sites after the permission-screen port.

## Verification

- [x] Confirm all decompiled app screen classes have an explicit mapping or documented intentional replacement; manifest activities and shared scan/list implementations cross-checked.
- [x] Check mapped layouts' controls, text resources, assets and click targets; 57 app layout XML files parse, key screen interactions compared above. Device visual comparison remains unavailable.
- [x] Run `git diff --check`; no whitespace errors (only Git line-ending notices).
- [x] Run focused Gradle build; JBR 21 and Android SDK supplied through temporary environment variables, `./gradlew :app:assembleDebug --no-daemon` succeeded.
- [ ] Run device smoke test for permissions, scanning, media selection/deletion and optimizer; `adb devices` found no attached device or emulator.
- [x] Confirm changed paths are inside `CleanApp/app` and protected screens are untouched; checked with `git status --short`.

## Findings so far

- File and similar photo lists lacked a deletion-in-progress guard; fixed in app.
- Optimizer selection lacked a deletion-in-progress guard; fixed in app.
- Trash cleanup's toolbar Back bypassed its in-progress guard; fixed in app.
- Tools' network gate accepted any active network; fixed to require Internet and validated capabilities.
- MainActivity hides and shows fragments when switching tabs. HomeFragment and CleanupFragment in the decompile refresh in `onHiddenChanged`; the port did not. Added refresh/cancellation hooks in app.
- Shared file scans finished immediately in the port. Applied the decompiled minimum scan durations (photos 2 s, folder 3 s, files 4.2 s). Animated scan art still needs visual comparison.
- Permission gate and its dialog now serve Home, Cleanup, Tools, FeatureResult and CleanupFinished; only Cleanup continues navigation after a grant, as in source.
- PermissionActivity was requesting notification access instead of the decompiled all-files and usage permissions. Reworked its UI and code for those two permissions; runtime validation remains.
- Decompiled standalone SettingActivity is present in its manifest but has no internal caller; CleanApp routes its Settings tab to SettingFragment. No protected settings code was changed.
- Rarely-used app rows previously opened Android uninstall directly; source opens application details. Fixed.
- Other shared scans now follow source minimum durations (optimizer 2 s, activity monitor 4.2 s, rarely-used/store 4.5 s) and finish the scan screen after opening results. Scan artwork is still pending.
- Activity monitor previously counted resumes and omitted foreground usage. It now tracks resume/pause sessions, de-duplicates launches, sorts by last launch and renders all three source fields.
- File traversal now uses the source depth limit of 12. Similar-photo groups now rank the best photo by pixel area, then size, matching the decompiled scanner.
- Large-file filter now uses the source extension sets and removes selections hidden by a filter; successful deletion clears the cached scan results.
- Deleting similar photos or screenshots now clears their cached scan results before returning to the flow.
- File lists now render source-style group selection rows, including a separate header for each duplicate group.
- Optimizer preview now estimates photo bytes by encoding in memory and video bytes with measured audio plus source bitrate formula.
- Optimizer selection now uses source-exclusive upper bucket bounds, drops hidden selections, and preserves selection when returning from the settings screen without a media change.
- Permission folder and scan artwork now use the available source assets; permission folder has a looping motion. Detailed scan motion and device rendering remain pending.
- Optimizer selection now groups media by date with group selection; compression settings now allow excluding an item and update the selected byte total.
- All five shared scan implementations now animate their art and route Back to Main while scanning; asset choices follow the source art type. The original multi-layer motion is simplified.
- Parsed all 57 `app` layout XML files successfully; `git status --short` shows no changes outside `app`.
- Rechecked the decompiled class inventory: 37 UI Activity/Fragment classes and 5 app Dialog classes are mapped in this audit. All 29 paths in decompiled `UiAssets` exist under `app/src/main/assets`. A second layout/drawable comparison found the source's `check_mark` absent from the port; added it to the scan-complete and cleanup-finished layouts. `fg_ripple_radius_24` remains a source-only ripple effect, replaced by port styling. The rebuilt APK succeeds after this change.
- Gradle build succeeded using `C:\Users\BaoThanhBin\.jdks\jbr-21.0.11` and the Android SDK under the user's local Android directory. Device behavior remains unverified because ADB found no device.

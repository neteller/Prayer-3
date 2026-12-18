# Foreground-service boundary investigation — 24 November 2026

## Historical conclusion and later release context

The November 24 investigation compared v0.1.13 (code 16) and v0.1.14 (code 17), then evaluated a local candidate based on v0.1.14. The candidate moved AlarmService to the two-argument foreground API using the manifest-declared mediaPlayback type. That API still enforces foreground-service validation and boot restrictions. The investigation found no executed boot-to-ringer path in the reviewed code.

The change shipped in [v0.1.15](https://github.com/samuelbeckman/expressive-clock/releases/tag/v0.1.15) (code 18). A later release changed the service classification using API-specific resources, so the mediaPlayback observations below describe the historical artifacts. The original Play warning was never independently verified as resolved. See the [v0.1.15 verification notes](../releases/v0.1.15-verification.md).

The QA cleanup did not rerun physical alarms, reboot tests, DEX analysis or Play review.

## Exact preserved artifacts

v0.1.13/code16 AAB SHA256: 548f3750b7a1809a250b5169f79ff8ee82d13014c92350d69cf52de7b456b682.
v0.1.14/code17 AAB SHA256: cfd7f31cbc05151a0b99e2836891b8ec218f25e55a5b54296fe658dcc3066b82.
Both local mapping.txt files byte-match each AAB's embedded BUNDLE-METADATA/com.android.tools.build.obfuscation/proguard.map. Code17 matches the verified published GitHub asset and preserved production-upload artifact. No independent Play Console download/scan receipt is available here; production use is reported by the owner.

In BOTH AABs d1.d(Service,Notification) is a synthetic API-model outline:
const/4 v0,1; const/4 v1,2; invoke-virtual {service,v0,notification,v1}, Service.startForeground(int,Notification,int).
Mapping's original synthetic owner is androidx.core.view.accessibility.AccessibilityNodeInfoCompat$$ExternalSyntheticApiModelOutline4. This name is a synthetic grouping context, not proof that AndroidX starts a service at boot.

Code16 merges widget boot and timer-ringing coroutine state machines in qv: original ClockWidgetProvider$onReceive$1, DigitalClockWidgetProvider$onReceive$1 and AlarmService$startTimerChime$1. Code17 separates these: widget.d, widget.j, x5 respectively. AlarmService$startRinging$1 is w5. BootReceiver coroutines remain app.expressiveclock.alarm.a/b. The mitigation therefore worked for the intended coroutine merge; repeating it is not a new fix.

Code17 still uses shared d1 for assorted graphics/accessibility API helpers AND the foreground start. AlarmService.a calls d1.d; distinct helper methods in that class implement unrelated UI APIs. A coarse class-level analyzer could associate these paths, but Google's internal reachability algorithm is unavailable: this remains a supported hypothesis, not proof of the scanner's root cause. d1 remaining unchanged alone does not prove the warning was refreshed for code17.

The two historical production manifests had exactly three BOOT_COMPLETED receiver declarations: BootReceiver, ClockWidgetProvider and DigitalClockWidgetProvider. Only BootReceiver is LOCKED_BOOT_COMPLETED/directBoot aware. No dependency adds another boot receiver. Their sole FGS declaration was AlarmService/mediaPlayback. The only source startForegroundService calls were AlarmReceiver.fire and AlarmReceiver.timerExpired. Restoration schedules AlarmManager/notifications; it does not invoke either ringing branch. Dependencies' mere presence is not execution evidence. No genuine prohibited boot-to-FGS execution was identified.

## Candidate experiments and actual DEX

Rejected experiment: a kept, obfuscatable RingingForeground wrapper. R8 STILL generated a shared API outline (sn0.l) containing the three-argument FGS call beside MotionEvent/Paint/RenderNode helpers. This only moved the problem. Removed the experimental helper and extra keep rule; original R8 rules retained byte-for-byte.

Retained candidate: use startForeground(Notifications.ID_RINGING,n) inside AlarmService. Final signed release-equivalent AAB is built with normal release shrinking/optimization, same targetSDK36/minSDK26 and unchanged code17/name0.1.14 (testing only; not a new uploadable release).
Actual DEX: one foreground invocation, located exclusively in Lapp/expressiveclock/alarm/AlarmService;, calling Service.startForeground(int,Notification). Zero three-argument foreground invocations in all base DEX. No shared API-outline foreground call remains. Merged manifest byte-for-byte decoded identical to production code17. No merged boot/widget+ringer coroutine sections in embedded mapping.

Added scripts/check_release_foreground_boundary.py, which reads the AAB's DEX using SDK dexdump and its embedded mapping. It rejects shared/duplicated foreground boundaries and merged boot/ringing coroutine mappings. Production code16 FAILS (merged coroutine);production code17 FAILS (shared foreground outline);candidate PASSES. This guards artifact structure, not Google's private callgraph. It is not proof that all arbitrary conservative callgraphs can no longer draw a false path.

## systemExempted evaluation

The app declares USE_EXACT_ALARM and its AlarmService only continues sounding/vibrating user alarms and timer expirations. Android explicitly permits qualifying exact-alarm apps to use systemExempted, including haptics-only alarms. Eligibility is demonstrably plausible for these user-facing alarm operations and is not restricted to preinstalled apps. It requires FOREGROUND_SERVICE_SYSTEM_EXEMPTED and manifest systemExempted;constant1024 was added API34. Ineligible use throws ForegroundServiceTypeNotAllowedException. It is absent from Android15's boot-restricted FGS list.

This could be semantically appropriate for an alarm-only FGS and would cover vibration-only behavior better than a generic media designation. The November candidate deferred the switch pending an API 26–33 compatibility strategy, timer-expiry coverage and Play declaration review. The later app source uses systemExempted on API 34 and later with mediaPlayback on API 26–33. This investigation provides no validation for that later change.

The historical mediaPlayback declaration requires FOREGROUND_SERVICE_MEDIA_PLAYBACK and remains forbidden from actual BOOT_COMPLETED startup on Android15+. Candidate retains both that permission and restriction. Existing exact-alarm delivery exemption is unchanged. systemExempted changes classification, not audio/vibrator/Snooze/Dismiss implementation;still needs real lifecycle validation. Play policy lists systemExempted/shortService exceptions to its general FGS criteria, but requires accurate declarations and any Console-requested supporting evidence;do not assume exemption guarantees acceptance or no review. No Play declaration changed.

Sources:
- https://developer.android.com/develop/background-work/services/fgs/service-types
- https://developer.android.com/about/versions/15/behavior-changes-15
- https://developer.android.com/about/versions/14/changes/fgs-types-required
- https://support.google.com/googleplay/android-developer/answer/13392821
- https://support.google.com/googleplay/android-developer/answer/16559646
- https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/core/java/android/app/Service.java
- https://r8.googlesource.com/r8/+/refs/heads/main/src/main/java/com/android/tools/r8/ir/desugar/apimodel/ApiInvokeOutlinerDesugaring.java

## November 24 verification and unresolved limitations

./gradlew bundleRelease assembleRelease assembleDebug testDebugUnitTest lintDebug lintRelease PASS. 112 JVM tests,0failures;12 Python tests PASS. Lint0errors:debug410warnings/6hints;release405warnings/5hints. Existing compiler/deprecation and self-signed JAR certificate/no-timestamp warnings remain. Candidate AAB JAR signature verified.

Galaxy S25 API36 and Pixel Fold API37 (active cover sw443): actual exact-alarm delivery, visible controls, real UI Snooze, one-minute native re-ring and UI Dismiss PASS. Audio playback logged at both firings;no independent human audible confirmation requested. Native active foreground service types=0x2 captured on BOTH devices, proving manifest type remains mediaPlayback. No app ForegroundServiceStartNotAllowedException,ForegroundServiceTypeNotAllowedException,SecurityException or fatal error captured. Both ringer services absent after Dismiss.

Both devices passed direct BootRecoveryProbe checks of one-shot, recurring, disabled, skipped-date and consumed-occurrence identities and triggers across three restorations. Pacific/Honolulu was supplied to the scheduler as an explicit zone. This exercised restoration directly, without changing the device timezone or testing physical Direct Boot. Shell synthetic BOOT_COMPLETED rejected by device security on both devices,not an app failure. No reboot this pass;earlier code17 physical reboot results remain prior evidence,not retested candidate. Pre-first-unlock ringing remains unsupported.

Physical tests used updated debug package,not the minified production package. Release DEX/manifest inspected separately. API26–35 devices not tested. Play analysis and a smoke test of the minified package were outside the investigation. All temporary test alarms removed;original saved alarms/preferences match baseline except monotonic nextId. No permission toggles. The November investigation left the existing QA sources outside its change.

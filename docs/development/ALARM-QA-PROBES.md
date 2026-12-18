# Alarm QA probes

Use an explicitly selected, dedicated test device with the debug app installed. The ringing layout test also requires the debug instrumentation test package. Install them through Android Studio or the Gradle install tasks when running a device session. The debug launcher labels are **Expressive Clock (Debug)** and **Clock (Debug)**.

Set `serial` to the device's ADB serial. For debug-app probes, this shell function accepts the class name followed by instrumentation arguments.

```sh
probe() {
  name=$1
  shift
  adb -s "$serial" shell am instrument -w "$@" "app.expressiveclock.debug/app.expressiveclock.$name"
}
```

Run one probe at a time. Real ringing probes require exact-alarm access, no imminent alarms or running timers, and permission to play sound or vibrate. UI probes expect English UI text. Notification action tests also need posting permission and a channel that exposes the actions. Fullscreen presentation is subject to Android's permission and device state. Screenshots and diagnostic dumps in the debug app's external files directory can contain device details. Remove those named probe outputs when finished.

| Probe | Purpose and example | Settings and cleanup |
| --- | --- | --- |
| Alarm card transitions | `adb -s "$serial" shell am start -n app.expressiveclock.debug/app.expressiveclock.AlarmCardTransitionProbeActivity --es mode rapid`. Also accepts `date`, `weekdays`, `--es date YYYY-MM-DD`, `--es select first`, and `--es sheet new` or `edit`. | In-memory only. Back out of the activity to end the fixture and release its screen-awake flag. |
| Alarm regression | `probe AlarmProbe` checks occurrence actions, media fallback/focus, and real alarm and timer expiry. Add `-e deferred true` to wait for the upcoming notification threshold. | Removes its alarm, timer and MediaStore audio fixture on exit. For a picked-audio check, grant the debug app access to a disposable WAV, restart its process, and run `probe AlarmProbe -e document filename.wav`. Add `-e releaseDocumentGrant true` only to release that disposable grant afterward. |
| Direct boot restoration | `probe BootRecoveryProbe -e command regression` and `probe DateAlarmProbe -e command regression` compare persisted IDs and expected triggers to system alarm records. | Calls restoration directly in the unlocked app process and can reschedule existing alarms from unchanged records. Compares an explicit Pacific/Honolulu scheduling zone without changing the device timezone. Removes temporary alarms on exit. OEM diagnostic output differences can affect the checks. |
| Physical reboot preparation | `probe BootRecoveryProbe -e command prepare -e minutes 8` or `probe DateAlarmProbe -e command prepare`. Record the reported fixture and deadline. A separate, explicitly planned reboot and unlock are needed to test actual boot delivery. | Prepare leaves a fixture across process death. BootRecoveryProbe also sets snooze to one minute. Run `probe BootRecoveryProbe -e command cleanup` or `probe DateAlarmProbe -e command cleanup` to remove the fixture and restore any saved setting. Pre-first-unlock ringing is outside this test. |
| Date and adaptive editors | `probe DateAlarmProbe -e command ui` checks date/weekday editing. `new-ui` checks creation. For a foldable, run `adaptive-prepare` and then `adaptive-ui` or `adaptive-folded`. | Uses temporary alarms. At READY_FOLD or READY_UNFOLD, change the hardware posture and acknowledge with `adb -s "$serial" shell run-as app.expressiveclock.debug touch files/adaptive-fold-continue` or `files/adaptive-unfold-continue`, respectively. Run `probe DateAlarmProbe -e command adaptive-cleanup` if preparation or testing is interrupted. A stranded `Date scheduling test` can be removed by ID with `probe DateAlarmProbe -e cleanupId ID`. |
| Real Snooze and Dismiss | `probe FollowupAlarmProbe -e presentation foreground` checks Snooze, native re-ring and Dismiss. Other presentations are `off`, `on`, `other`, and `landscape`. `probe DateAlarmProbe -e command ring` and `ring-recurring` cover dated and recurring alarms. | Temporarily sets snooze to one minute. Landscape also temporarily locks user rotation. The screen or foreground app can change. Normal exit restores saved preferences and rotation. After interruption use `probe FollowupAlarmProbe -e command cleanup` or `probe DateAlarmProbe -e command ring-cleanup`. |
| Ringing window and launcher aliases | `adb -s "$serial" shell am instrument -w app.expressiveclock.debug.test/app.expressiveclock.RingingLayoutInstrumentation` checks both launcher labels, ringing action bounds and compact-display orientation. | Uses a silent, unscheduled fixture with a real ringing token. Restores both launcher component overrides and closes the ringing activity on exit. |

An app process killed mid-run cannot execute its cleanup. Use the matching cleanup command for probes with a saved marker. For other probes inspect the debug app for named test fixtures, dismiss any still-ringing fixture, and remove only its alarm, timer or audio file. Use a disposable debug profile for interrupted launcher-alias tests so no preferred launcher state is lost.

# Clock feature checklist

## v0.1.26 roadmap status

[Shipped on GitHub](https://github.com/samuelbeckman/expressive-clock/releases/tag/v0.1.26): F12 widget background opacity, F15 compact widget sizing where the launcher permits, and F18 versioned backup and restore. Named presets, timer completion alerts, keep-awake switches, short alarm ramps, direct city reordering and city-specific digital widgets also shipped.

Look ahead ships with a forward-only 24-hour range and 15-minute snapping. Backward preview remains open in #12. Timer fullscreen support shipped, with final locked-device verification still tracked under #31. F4 Galaxy Watch synchronisation remains an investigation.

The table records pre-release work from the v0.1.25-based development build. Its device observations are historical. The QA cleanup did not rerun them. See the [v0.1.26 verification notes](../releases/v0.1.26-verification.md) for release-candidate coverage.

| Work | Implementation | Verification and remaining work |
| --- | --- | --- |
| [#32](https://github.com/samuelbeckman/expressive-clock/issues/32) | Add 5 s and 10 s choices to the existing volume ramp | Gain curve tested deterministically. Physical audio ramp measurement pending. |
| [#31](https://github.com/samuelbeckman/expressive-clock/issues/31) | Reuse the in-app finished timer layout and its Dismiss control. Completion notification also offers Restart and Extend. | Pixel foreground, unlocked background and locked fullscreen paths exercised. The locked screen was captured with Android reporting deviceLocked=1 and fullscreen permission allowed. Restart from the lock-screen notification produced a new alert. Extend started a fresh 60-second countdown. Stop cleared the finished timer and ringer. With fullscreen permission denied and the BuzzKill rule removed, the new alert showed Stop, Restart and Extend in the lock-screen shade. Per-timer notification IDs prevent a previously snoozed notification from suppressing the next completion. |
| [#30](https://github.com/samuelbeckman/expressive-clock/issues/30) | Independent Timer and Stopwatch keep-awake preferences, initially off | Pixel window hold/release observed for both sessions. Stopwatch Start responded on the first tap. |
| [#27](https://github.com/samuelbeckman/expressive-clock/issues/27) and [#17](https://github.com/samuelbeckman/expressive-clock/issues/17), F18 | Named active timers and preset slots. Versioned export and restore in General settings. | Codec and future alarm checks in JVM tests. Pixel document-picker export, confirmed restore and malformed file rejection exercised. |
| [#12](https://github.com/samuelbeckman/expressive-clock/issues/12) | World Clock Look ahead with a forward-only 24-hour slider in 15-minute increments and a Now control | Pixel cross-date preview on city grid and analogue clock. Fractional offsets and DST spring-forward tested deterministically. |
| [#11](https://github.com/samuelbeckman/expressive-clock/issues/11) | Choose a saved city or catalogue location in the digital widget editor. The instance uses Android TextClock with an explicit timezone. | Tokyo and San Francisco time shown together on Pixel Launcher, retained after process exit and a debug APK update. Reboot validation pending. |
| F12 | Widget background fill opacity with live preview | Alpha arithmetic verified by unit tests. Pixel Launcher rendered Tokyo at 43% and San Francisco at 0%, with legible clock content. Analogue and local digital opacity matrices remain pending. Outlines are configured separately. |
| F15 | Lower resize minimum to 44 dp, retaining default placement sizes | Launcher determines available cells. Tokyo resized to 1×1 on Pixel Launcher. Analogue and local digital compact layouts and other launchers remain unverified. |
| World Clock ordering | Shipped city cards support direct drag reordering with the local card pinned. Saved order is included in backups. | Dragged Delhi to the first saved-city position on Pixel and saved the order. The original order was restored from the exported file. |
| Long city labels | Grid reserves room for three lines. The selected city wraps when its animated one-line title would require shrinking. Widget location label supports two lines. | Peter B’s exact Pixel 9 Pro XL layout is unconfirmed. A large-text layout matrix remains pending. |
| F4 | Galaxy Watch work limited to existing system notification bridging and occurrence-scoped phone actions | Watch hardware and a product decision are required for a dedicated Wear OS app. See below. |

## Galaxy Watch capability

- **Mirrored alerts.** Wear OS can bridge the phone’s existing alarm notifications and expose their actions when allowed by the paired device’s notification settings. Snooze and Dismiss already carry a unique ringing token and reject actions for a previous occurrence. That is also useful when a bridged notification briefly remains visible after the phone stops ringing. [Wear OS notifications](https://developer.android.com/training/wearables/notifications) · [Bridging options](https://developer.android.com/training/wearables/notifications/bridger)
- **Controls in an Expressive Clock watch app.** A companion could use MessageClient to send occurrence-scoped commands to the phone, with explicit acknowledgement or an offline state. The watch and phone packages need matching names and signing identities. A supported Galaxy Watch running Wear OS, a paired Android phone and device testing are required. [Choose a Data Layer client](https://developer.android.com/training/wearables/data/client-types) · [Data Layer overview](https://developer.android.com/training/wearables/data/overview)
- **Independent watch ringing.** This requires a watch app with local scheduling, persisted alarm definitions, offline and reboot recovery, and a decision about which device rings. Data Layer can replicate definitions. The application would resolve concurrent edits, cancellation conflicts and simultaneous ringing. Compatibility with Samsung’s stock Clock would require a supported public integration point, which this pass did not establish. [Synchronize data with the Data Layer](https://developer.android.com/training/wearables/data/sync)

No Galaxy Watch behavior was device-tested. The Pixel tests cover only the phone side.

## Historical tracker disposition

- [#7](https://github.com/samuelbeckman/expressive-clock/issues/7) already links [v0.1.13](https://github.com/samuelbeckman/expressive-clock/releases/tag/v0.1.13), which introduced hiding in detected immersive fullscreen mode on Android 11 and later. Leave open for player and game compatibility feedback.
- [#25](https://github.com/samuelbeckman/expressive-clock/issues/25) remains an open Android 10 / Galaxy J6 / One UI Launcher report. Modern Pixel widget tests do not establish compatibility on that combination.
- [#19](https://github.com/samuelbeckman/expressive-clock/issues/19) and [#28](https://github.com/samuelbeckman/expressive-clock/issues/28) are outside this pass.
- [PR #21](https://github.com/samuelbeckman/expressive-clock/pull/21) by @erk-dnr was [closed as superseded](https://github.com/samuelbeckman/expressive-clock/pull/21#issuecomment-7758142724). Native Live Updates shipped independently in [v0.1.24](https://github.com/samuelbeckman/expressive-clock/releases/tag/v0.1.24). The v0.1.26 development pass adapted the explicit notification permission check and applied a paused label to the stopwatch while retaining the shipped promotion checks.
- [PR #22](https://github.com/samuelbeckman/expressive-clock/pull/22) by @erk-dnr was selectively adapted for the Timer Start and Stopwatch Lap button states. The [pre-release reply](https://github.com/samuelbeckman/expressive-clock/pull/22#issuecomment-7758288979) predates the adapted controls in v0.1.26. The timer already has padded in-app digits and the stopwatch first-tap fix shipped in [v0.1.25](https://github.com/samuelbeckman/expressive-clock/releases/tag/v0.1.25). The shared countdown formatter and start interaction timing remain compatible with their existing callers.

## Historical verification and limits

The debug APK was installed alongside the production APK over wireless ADB on a Pixel 10 Pro XL running Android 17. After the BuzzKill rule was removed, the alarm probe waited for the asynchronous upcoming notification and passed. It exercised a scheduled snooze delivery, one-shot disarming, ringing notification dismissal, an occurrence action, stale-start protection, media focus, audio fallback and native timer expiry. The actual 5-second and 10-second speaker ramps still require acoustic verification.

The launcher controls 1×1 eligibility. Android controls fullscreen notification presentation, and users can disable notifications entirely. The restore format starts at version 1. Malformed data and unsupported older or newer version numbers are rejected before the replacement transaction.

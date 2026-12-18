# Archived reply review for v0.1.26

The pre-release drafts have been retired. This record compares them with [v0.1.26](https://github.com/samuelbeckman/expressive-clock/releases/tag/v0.1.26) and the published discussion. It is an archive for reference.

| Thread | Shipped behavior |
| --- | --- |
| [#32](https://github.com/samuelbeckman/expressive-clock/issues/32) | Gradual volume increase offers 5- and 10-second ramps. Historical testing verified the gain curve. Acoustic timing remains unverified. |
| [#31](https://github.com/samuelbeckman/expressive-clock/issues/31) | Timer completion stays in-app on Timer. Android can show the fullscreen alert elsewhere when allowed. The completion notification offers Stop, Restart and Extend. |
| [#30](https://github.com/samuelbeckman/expressive-clock/issues/30) | Timer and Stopwatch have separate **Keep screen awake** switches for a running session on its visible page. |
| [#27](https://github.com/samuelbeckman/expressive-clock/issues/27) and [#17](https://github.com/samuelbeckman/expressive-clock/issues/17) | Timer presets accept optional names. **Settings → General** supports backup and restore for settings, alarms, presets, saved cities and widget styles. Restore asks before replacing saved data. Widgets are placed through the launcher. |
| [#12](https://github.com/samuelbeckman/expressive-clock/issues/12) | World Clock shipped **Look ahead**, with 15-minute steps up to 24 hours forward. The bidirectional draft described an earlier implementation. |
| [#11](https://github.com/samuelbeckman/expressive-clock/issues/11) | Each Digital Clock widget can follow the time in its selected city. |
| [PR #22](https://github.com/samuelbeckman/expressive-clock/pull/22) | The disabled zero-duration Timer Start and paused Stopwatch Lap states were adapted in v0.1.26. The first-tap Stopwatch change was already available in v0.1.25. |

See the [release notes](../releases/v0.1.26.md) and [historical verification](../releases/v0.1.26-verification.md).

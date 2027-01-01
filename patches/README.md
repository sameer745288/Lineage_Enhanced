# Patches

Small fixes for other repositories that cannot be made from this one.

| Patch | Why |
| --- | --- |
| `frameworks/base/0001-add-volume-key-haptics.patch` | Only SystemUI can tell the volume keys from the slider. Adds a tick per step and a bump at both ends |
| `frameworks/base/0002-SystemUI-add-the-Live-Bar.patch` | Adds `livebar/` to SystemUI and asks it about the clock size and motion, the stock media player, the always-on display icons, the charging text and the place, touches and shelf of the notifications |
| `frameworks/base/0003-SystemUI-add-the-volume-slider.patch` | Adds `volume/` to SystemUI, gives the slider its places in Quick Settings and keeps the volume dialog away while the slider is in view |
| `packages/apps/Launcher3/0001-ignore-invalid-scales.patch` | An invalid icon or folder scale crashed the launcher |
| `packages/apps/Launcher3/0002-add-dock-drawer-and-density-options.patch` | Applies the options of `launcher/` |
| `packages/apps/Launcher3/0003-hide-hidden-apps-from-suggestions.patch` | Hidden apps could show up among the most used apps |
| `packages/apps/Launcher3/0004-apply-the-first-suggestions.patch` | The most used apps stayed after turning them off |
| `packages/apps/Updater/0001-ask-for-OEM-unlocking.patch` | On a phone locked with the key of its own ROM, the Updater asks to turn on OEM unlocking before it installs an update. Without it, a broken update could not be repaired |

Add one only when there is no other way, and keep it as small as possible, at
`patches/<project path>/0001-name.patch`, for example
`patches/packages/apps/Settings/0001-name.patch`, made with `git diff` in that project.

Nothing applies patches automatically. Run `tools/enhanced.py patch apply` after a sync and
`tools/enhanced.py patch revert` to undo them. Both can run again safely.

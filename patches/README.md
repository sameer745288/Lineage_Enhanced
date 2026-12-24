# Patches

Small fixes for other repositories that cannot be made from this one.

| Patch | Why |
| --- | --- |
| `frameworks/base/0001-add-volume-key-haptics.patch` | Only SystemUI can tell the volume keys from the slider. Adds a tick per step and a bump at both ends |
| `frameworks/base/0002-SystemUI-let-Enhanced-charging-take-over.patch` | Adds `charging/` to SystemUI and asks it before the stock charging effects play |
| `frameworks/base/0003-SystemUI-add-the-Live-Bar.patch` | Adds `livebar/` to SystemUI and asks it about the clock size and motion, the stock media player and the always-on display icons |
| `frameworks/base/0004-SystemUI-add-the-volume-slider.patch` | Adds `volume/` to SystemUI, gives the slider its places in Quick Settings and keeps the volume dialog away while the slider is in view |
| `packages/apps/Launcher3/0001-ignore-invalid-scales.patch` | An invalid icon or folder scale crashed the launcher |
| `packages/apps/Launcher3/0002-add-dock-drawer-and-density-options.patch` | Applies the options of `launcher/` |
| `packages/apps/Launcher3/0003-hide-hidden-apps-from-suggestions.patch` | Hidden apps could show up among the most used apps |
| `packages/apps/Launcher3/0004-apply-the-first-suggestions.patch` | The most used apps stayed after turning them off |

Add one only when there is no other way, and keep it as small as possible, at
`patches/<project path>/0001-name.patch`, for example
`patches/packages/apps/Settings/0001-name.patch`, made with `git diff` in that project.

Nothing applies patches automatically. Run `tools/enhanced.py patch apply` after a sync and
`tools/enhanced.py patch revert` to undo them. Both can run again safely.

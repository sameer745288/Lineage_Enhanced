# Lineage_Enhanced

Additions to LineageOS 24 (Android 17) that stay out of the LineageOS repositories.
The first one is a redesigned **About phone** page. This is an unofficial project and not a
LineageOS release. The page shows the version and release type that the build itself reports.

## Add it to a build

1. Copy `manifests/lineage_enhanced.xml` to `.repo/local_manifests/` and sync. The path has to be
   `vendor/Lineage_Enhanced`.
2. Add one line to the product makefile:

   ```make
   $(call inherit-product, vendor/Lineage_Enhanced/lineage_enhanced.mk)
   ```

3. Run `vendor/Lineage_Enhanced/tools/enhanced.py check`, then build as usual.

## Turn it off or remove it

- **Off:** set `LINEAGE_ENHANCED_ABOUT := false` before the line above.
- **Removed:** delete that line and the manifest entry.

Both bring back the stock Settings app. Run `m installclean` before the next build, so the output
does not keep the other Settings app.

## How it works

`LineageEnhancedSettings` is the stock Settings app (`Settings-core`, unmodified) plus the library
`LineageEnhancedAbout`. It has the same package name and platform certificate, and it
`overrides` the `Settings` module. No file outside this repository changes.

- `settings/res/xml/` replaces two Settings screens. Every stock preference is still there with
  its own controller, so reveal dialogs, the screen lock check, Developer options, the Easter egg
  and SIM handling are the stock code.
- The detail pages are the stock About phone fragment, reduced to some of its categories.
- Search results and deep links for a row that moved open the page that now has it.
- The hero artwork has four layers, each with its own system colour in
  `about/res/values/colors.xml`.

| Path | Content |
| --- | --- |
| `about/` | Code, resources and tests, for any device |
| `devices/asteroids/` | Nothing Phone (3a): device app entries and processor name |
| `settings/` | App manifest and the replaced Settings resources |
| `tools/enhanced.py`, `compat/` | Compatibility check and its baseline |
| `patches/` | Optional patches, none needed now |

The device card appears only when the activities in `devices/asteroids` are installed. It opens
them and changes nothing in that app. For another device, replace that directory in `Android.bp`.

## After a LineageOS update

```sh
vendor/Lineage_Enhanced/tools/enhanced.py check
```

It names every preference, attribute, method or app module setting that changed in Settings.
Update the file it names. If the app module changed, mirror that in `Android.bp` and run
`tools/enhanced.py accept`. To build before that is done, turn the feature off.

## Tests

`atest LineageEnhancedAboutTests` runs the host tests.

## Licenses

Apache 2.0, see `LICENSE`. Icons are from Lucide, see `NOTICE`.

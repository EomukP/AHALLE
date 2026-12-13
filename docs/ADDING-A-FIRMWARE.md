# Adding a firmware

AHALLE finds patch locations with recipes, not fixed addresses.

- A recipe (`profiles/recipes/seh.json`, `aosp.json`, `apk-seh.json`, `apk-aosp.json`) lists
  each patch item with a symbol, an offset and the SHA-256 of a masked instruction window.
  The masks hide values that change between builds, such as addresses and stack sizes.
- On the device, `AhalleLocate` matches the recipe against the stock files. A moved item must
  match exactly once inside its function. If any item is missing or ambiguous it stops and
  names the item; it never guesses.
- Support for a new firmware is therefore: run the locator on the new files. If it finds
  every item there is nothing to add. If one item fails, send the item name.

## Reference templates

The device builds its own files from two templates, `module/profiles/seh.sh` and
`module/profiles/aosp.sh` (with `profiles/seh/` and `profiles/aosp/`). They are named after
the audio HAL type, not after a device. Each was derived from one reference device:

| Template | Audio HAL | Derived from |
|---|---|---|
| `seh` | Samsung SEH (`libsehbluetooth_audio_session_aidl.so`) | Samsung Galaxy Z Fold7 (SM-F966N), firmware F966NKSUECZK5 |
| `aosp` | AOSP (`libbluetooth_audio_session_aidl.so`) | Samsung Galaxy S26 Ultra (SM-S948U1), firmware S948U1UEU5BZJA |

The Fold7, the S25 and the S25+ (all on the `seh` template) were run on real devices. The S26 Ultra files were analysed on a PC.

## Adding a variant

```sh
python tools/make_recipes.py INPUTS_FOLD7 INPUTS_S26U [INPUTS_S26FE]
```

rebuilds the recipes from known stock files. A new variant is an extra window (`alt`) under
the item that differs. Then run `tests/locate_golden.py` to compare the Java locator with the
reference mapper on every recipe and firmware pair.

## Reporting a failure

Use Save report in the app and attach `/data/adb/ahalle/install.log`. They name the failing
item.

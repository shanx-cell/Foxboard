# Fox Keyboard Emoji System

The emoji catalogue is generated from Unicode Emoji 17.0 `emoji-test.txt` and CLDR English annotations. It contains fully-qualified RGI emoji sequences in official CLDR order, including skin-tone sequences, gender variants, family and profession ZWJ sequences, flags, keycaps, variation selectors, and other multi-code-point sequences.

The picker exposes Recent, Favorites, Smileys, People, Animals, Food, Travel, Activities, Objects, Symbols, and Flags. Search uses CLDR names and keywords. Long-pressing an emoji opens actions for adding or removing it from Favorites and, where available, selecting a skin tone. Favorites, Recent, and frequency counts are stored locally as Unicode sequences in `SharedPreferences`, so changing the rendering profile does not delete the user's history.

Emoji insertion uses normal `InputConnection.commitText()` with the complete Unicode sequence. This preserves ZWJ sequences, skin-tone modifiers, variation selectors, and regional-indicator flags. The receiving application remains responsible for rendering the inserted text.

## Rendering profiles and licensing

Android system emoji rendering is used as the safe, compatible renderer. The Android, iPhone, WhatsApp, and Facebook options are persisted rendering profiles with system-font fallback. Exact Apple, WhatsApp, and Facebook artwork is not bundled because those artwork sets are proprietary and cannot be redistributed without the appropriate licenses. Selecting those profiles therefore changes the active profile and refreshes the picker/quick row, but does not claim to reproduce proprietary artwork.

The official Unicode data is descriptive data and not a vendor artwork set. The generated asset does not contain copied images or proprietary font files.

## Source references

- Unicode Emoji 17.0 data: https://www.unicode.org/Public/17.0.0/emoji/
- Unicode CLDR annotation charts and keyword guidance: https://www.unicode.org/cldr/charts/latest/annotations/index.html
- Android system emoji rendering guidance: https://developer.android.com/distribute/aep/aep-req-system-emojis

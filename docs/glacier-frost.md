# Glacier Frost

A separate selectable theme inspired by the supplied ice-glass reference. Select Settings & Themes → Glacier Frost (blue/ice swatch beside Rusted Winter). Existing Winter and other palettes remain selectable. Optional snowfall uses the existing snow preference; default on for Glacier if no preference exists. It is confined to Home/main and entry screens and avoids header and bottom navigation. Native gradient rims and shallow ice shapes are attached to selected home, feed, navigation, and profile cards. Compose club screens use the matching palette, not the XML ice overlays. Original screenshot is not used as an interface asset.

## Verification
- Android debug build and unit tests; change themes repeatedly and restart offline.
- Verify swatch, club navigation, posting, long author names, scrolling, like action, profile, keyboard, system insets and switch snowfall off/on.
- Check the native approximation on small and large Android devices; ice decoration must never obscure text or intercept taps. Check other themes remain unchanged.
- No backend/rules changes. This branch builds on improve/campus-ui-polish; merge the base PR first.

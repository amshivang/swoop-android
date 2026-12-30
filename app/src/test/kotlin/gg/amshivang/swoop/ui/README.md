# ui tests

Robolectric and Roborazzi screenshot tests for Swoop's Compose screens.

- `Shots.kt` — shared phone viewport qualifier (`411 x 914 dp`, 420 dpi), animation-off helper, and image capture helper
- `SetupShots.kt` — onboarding welcome, consent gate, restricted settings, permissions, shortcut, and pairing walkthroughs
- `DetailsShots.kt` — Overview, Diagnostics, and Privacy tabs, incomplete-setup guards, and locale fallback checks
- `ThemeShots.kt` — light and dark theme component sheets
- `home/` — Home screen model tests and rendered shots

Rendered PNGs are written to `app/build/scratch/roborazzi/` for manual inspection. They are not compared against golden files.

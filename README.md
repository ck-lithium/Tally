# Tally

A calm, fully offline calorie and progress tracker for Android. Log a day of food in under a minute,
see kcal and protein left, cook from recipes with live macros, and track a weekly weigh-in with photos.

![Today, a recipe and Progress](docs/screenshots.png)

- **Four numbers only:** kcal, protein, carbs, fat.
- **Fast logging:** tick a planned meal (1 tap), re-log a recent food (2 taps), add a food by search and grams (4 taps).
- **Generic foods:** one entry per raw ingredient, values per 100 g, based on USDA FoodData Central.
- **Recipes and planning:** portion scaling, live macros while editing, a week template.
- **Fits my day:** every food and recipe you add or plan shows its kcal against what is left of the day.
  Options that don't fit are dimmed but still one tap away, with a smaller portion that fits when there is one.
  Batch recipes always count one box. An over-target plan offers one-tap fixes, and **Suggest a day** builds a
  balanced day from your recipes.
- **Batch-cooking days:** pick them in Settings, and a batch lunch or dinner planned or suggested on one of them is also
  planned for the same meal on the next ones, as long as its boxes last. On other days it is a single portion.
- **Shopping:** pick dishes and single foods, and their ingredients add up to one list to tick off. **Suggest a day**
  prefers the dishes you shopped for.
- **Progress:** weigh-ins with optional tape measurements and photos, a chart with photo thumbnails.
- **Private:** no account, no analytics, no ads, no Google Play services. Data stays on the phone.
  The only network use is the optional **Update food data** button in Settings.

## Install with Obtainium

1. Install [Obtainium](https://github.com/ImranR98/Obtainium).
2. **Add app** → paste this repository's URL: `https://github.com/ck-lithium/Tally` → **Add**.
3. Obtainium installs the latest release and shows an update whenever a new one is published.
   Updates install over the old version and keep all data.

Back up from **Settings → Backup → Export** now and then: it writes one `.zip` (data and photos) wherever you choose.
Android's cloud backup is switched off on purpose; the zip is the backup.

## Build

Requirements: JDK 17 and the Android SDK (Gradle downloads the rest).

```sh
./gradlew testDebugUnitTest   # unit tests (macro maths, search, seed data, merge rules)
./gradlew assembleDebug       # debug APK, installs next to the release app as io.github.cklithium.tally.debug
```

Stack: Kotlin, Jetpack Compose, Material 3, Room, DataStore, Coil. Single module, MVVM, manual DI (`AppContainer`).

## Food data

`data/foods.csv` is the source of truth (values per 100 g). A Gradle task turns it into `foods.json`, which is
bundled in the APK and attached to every GitHub Release for **Update food data**. Seed recipes and the
*Sample week* template live in `data/recipes.json`.

To change the list: edit the CSV, bump its `# version:` line, tag a release. Phones pick it up on their next
app update or with **Update food data**. Foods the user edited or created are never overwritten, nothing is
deleted, and past log entries keep their own numbers.

Food values are rounded approximations based on [USDA FoodData Central](https://fdc.nal.usda.gov/) (public domain, CC0).

## Releasing

Every release is a git tag `vMAJOR.MINOR.PATCH`. The tag sets `versionName` (`1.2.3`) and
`versionCode` (`10203`), so each release is a higher version and Obtainium sees it as an update.
`.github/workflows/release.yml` runs the unit tests, builds a signed, minified APK and publishes a
GitHub Release with `tally-<version>.apk` and `foods.json`. `ci.yml` builds and tests every push to `main`.

### One-time signing setup

The release key must stay the same forever: Android only installs an update signed with the same key.
Keep the keystore and its password somewhere safe outside the repository (for example a password manager).

```sh
keytool -genkeypair -v -keystore tally-release.jks -alias tally \
  -keyalg RSA -keysize 4096 -validity 36500
# Use the same password for the keystore and the key when asked.

base64 -w0 tally-release.jks | gh secret set KEYSTORE_BASE64
gh secret set KEYSTORE_PASSWORD   # paste the password
gh secret set KEY_PASSWORD        # same password
gh secret set KEY_ALIAS --body tally
```

Then release with:

```sh
git tag v0.1.0 && git push origin v0.1.0
```

To build a signed release locally, create a git-ignored `keystore.properties` in the project root:

```properties
storeFile=/path/to/tally-release.jks
storePassword=…
keyAlias=tally
keyPassword=…
```

### Database changes

Room's schema is exported to `app/schemas/`. Any change to an entity bumps the database version and adds a
migration in `TallyDatabase.MIGRATIONS`. Destructive migration is never used, so updates keep all data.

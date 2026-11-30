# Google Play listing: Linger

Copy each field into Play Console. Character limits are checked by
`python3 android/PlayStore/check_listing.py`.

## App name (max 30)

```
Linger: Slow Down Audio
```

## Short description (max 80)

```
Change audio speed, keep the pitch. Slow down podcasts, lessons and music.
```

## Full description (max 4000)

```
Linger slows down or speeds up any audio file without changing its pitch, so voices still sound like themselves and music stays in tune.

Slow a fast talker down to 70% to catch every word, or speed up a long recording to 130% to get through it faster. Then save the new file or send it anywhere.

GREAT FOR
• Language learning: slow down native speakers until you can follow along
• Learning music by ear: hear fast passages note by note, still in the right key
• Podcasts, lectures and interviews: speed up the slow parts or slow down the dense ones
• Voice recordings and meeting notes: make them easier to transcribe

HOW IT WORKS
• Open a file, or share one to Linger from Files, Recorder, Drive, Gmail or WhatsApp
• Drag the speed slider from 70% to 130%. Playback changes as you drag, so you hear the result instantly
• Tap Process & Share to make a new copy, named so you can tell it apart (for example "interview-75-slower.m4a"), then share it or save it to your phone

PRIVATE BY DESIGN
Linger works entirely on your phone. Your audio is never uploaded, there's no account to create, and the app collects no data at all. It doesn't even ask for internet access.

Works with MP3, M4A, WAV, Opus, FLAC and most other audio formats.
```

## Store settings

| Field | Value |
|---|---|
| App or game | App |
| Free or paid | Free |
| Category | Music & Audio |
| Tags | Music & Audio, Education, Productivity (pick what Play offers) |
| Contact email | Your developer email (required, shown publicly) |
| Website | https://paulhardman.github.io/linger/ |
| Privacy policy | https://paulhardman.github.io/linger/privacy.html |

## App content answers (Policy → App content)

| Section | Answer |
|---|---|
| Privacy policy | https://paulhardman.github.io/linger/privacy.html |
| Ads | No, my app does not contain ads |
| App access | All functionality is available without special access |
| Content rating | Questionnaire category "All other app types"; answer No to everything → rated Everyone / PEGI 3 |
| Target audience | 13 and over (picking under-13 ages pulls in the Families policy; not needed) |
| Data safety | "Does your app collect or share any of the required user data types?" → **No**. Encryption in transit: not applicable (no data sent). Account deletion: no accounts |
| Government app | No |
| Financial features | None |
| Health | None |
| News app | No |
| Foreground service permissions | Media playback: "Lets the speed preview keep playing when the screen is locked or the user switches apps." Video link optional |

## Graphics

| Asset | File | Size |
|---|---|---|
| App icon | `PlayStore/icon-512.png` | 512 × 512 |
| Feature graphic | `PlayStore/feature-graphic.png` | 1024 × 500 |
| Phone screenshots | `PlayStore/screenshots/*.png` | 1080 × 1920 |

Regenerate with `android/tools/make_feature_graphic.py` and `android/tools/make_screenshots.sh`.

## Release notes (first release)

```
First release of Linger for Android.
```

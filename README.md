# SYB

A personal Android home screen (launcher) that keeps social media under control.
Black and white, minimal, and built for one phone: a Samsung Galaxy S25 Ultra on Android 17.

## What it does

### Home screen
- Pure black, two pages, white one-colour app logos and the Tinos font (a free Times New Roman look-alike) everywhere.
- Two big clocks side by side: Canada (EST/EDT) on the left and Sri Lanka (SLST) on the right, each with its own date and AM/PM.
- Page 1: the clocks, Mom and Dad call buttons (tap to call, long-press to pick the contact), a Whoop battery widget, a calendar widget, and 10 pinned apps.
- Page 2: weather, Samsung Optimize, two birthday countdowns and screen time.
- A bottom bar on both pages: Messages, Phone, Settings, Clock and Camera.
- Swipe up anywhere for a pop-up search of every app, matched anywhere in the name ("tube" finds YouTube). Names starting with what you typed come first, A to Z.
- Swipe down anywhere to pull down notifications and quick settings.
- On page 1, swipe as if going further left to open Claude.
- In search, the first scroll hides the keyboard a second scroll down goes back to the home screen, and scrolling up brings the keyboard back.
- Double-tap empty space to turn the screen off.
- Quick animations: icons shrink slightly when pressed, apps zoom open from the icon you tapped, and the search pop-up, block screen and quiz fade in.

### Blocker
- Blocks Instagram, TikTok, Facebook and X, plus YouTube Shorts and those sites in Chrome. Normal YouTube and Messenger stay free.
- Opening a blocked app shows a black screen with **Start Session**:
  - a session lasts **5 minutes**, with a draggable timer pill showing on every screen;
  - after it ends, the app sends you home and you are **locked for 30 minutes**;
  - you get **20 sessions a day**, shared across all blocked apps, and the count resets at midnight.
- Its state is saved, so restarting the app or rebooting the phone doesn't reset it.
- **Breaks:** twice a day, **Take a 30-min break** (at the bottom of the block screen) unblocks everything for 30 minutes, for commutes or work breaks. There's no timer pill during a break; instead you get a notification at 5 minutes left and 1 minute left. Breaks don't count toward the 20 and have no lockout after them.
- If a YouTube update breaks Shorts detection, it blocks all of YouTube instead and sends a notification.

### Emergency unlock
- When you're locked out or out of sessions, **Emergency unlock** gives you 5 multiple-choice questions (A to E), quick-recall at first-year university level.
- **4 of 5 right** unlocks a normal 5-minute session, which counts toward the 20. Fewer than 4 gives you a new set to try again.
- It works offline: no internet and no AI.
- The questions cover Calculus I (MTH140) and Physics: Mechanics (PCS211) and live in a plain text file, [`app/src/main/assets/questions.txt`](app/src/main/assets/questions.txt). The format is explained at the top of that file.
- To change the questions without rebuilding the app, put an edited copy on the phone at `Android/data/com.shenal.studyyoubitch/files/questions.txt`.

## How it's built
- Kotlin and Jetpack Compose, minimum Android 13 (API 33), target Android 17 (API 37).
- The home screen is an Activity registered as a HOME app. Widgets are embedded with `AppWidgetHost`.
- An **Accessibility Service** does three jobs: double-tap to sleep, drawing the block screen and timer pill on top of other apps, and reading what's on screen in YouTube and Chrome to spot Shorts and blocked websites.

## Install
1. Open the project in Android Studio and run it on the phone, or build it with `gradlew assembleDebug` and install the APK.
2. Set **Study You Bitch** as the default home app.
3. Turn on its service in **Settings → Accessibility → Installed apps → Study You Bitch**. The blocker and double-tap need it.

The pinned apps and widgets are chosen for one specific phone, so on another phone some spots will be empty.

## Credits
- Font: [Tinos](https://fonts.google.com/specimen/Tinos) by Steve Matteson, SIL Open Font License.

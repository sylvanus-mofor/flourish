# Flourish for Android

Flourish is a native Kotlin and Jetpack Compose prayer app. Its devotionals, prayer moments, situation-based suggestions, private journal and selectable offline Bible editions work on first launch without an account or network connection.

## Install on a phone

1. Open this folder in Android Studio. Use Android SDK 36 and the Studio bundled JDK. Allow Gradle to fetch dependencies.
2. Enable Developer options and USB debugging on a phone running Android 8 or newer. Connect the phone and accept its debugging prompt.
3. Select the `app` run configuration and the phone, then select **Run**. From PowerShell at the project root, `.\gradlew.bat :app:installDebug` does the same install when ADB recognizes the phone.
4. Try the Today, Bible and Journal tabs in airplane mode. Create a tagged prayer, mark it answered, save a Bible note and restart the app. All should remain available.
5. Press buttons, scroll a page title and open and close a journal dialog. Enable **Remove animations** in Android accessibility settings and check that button scaling and other custom motion stop. The setting name can vary by device.

`.\gradlew.bat :app:testDebugUnitTest :app:connectedDebugAndroidTest` runs the focused Android tests. The second task requires a connected phone or emulator.

## Personalize Flourish

- In **More > Appearance**, select **System**, **Light** or **Dark**. Flourish remembers your choice.
- **Today > Prayer moments** uses local device time: Morning from 5:00 a.m., Afternoon from noon and Bedtime from 8:00 p.m. Choose any prayer moment from the menu to override the suggestion until you leave Today.
- In **Bible > Read**, choose the book and chapter from the two menus. The arrow buttons still move one chapter at a time.
- Select **Add widget** in Flourish or add **Today's verse** from your launcher's Widgets menu. Choose the font and background opacity before placing it. The verse text scales to fill the widget, so resizing it never leaves a large empty gap. From Flourish, select **Continue to launcher**. On Pixel Launcher, tap the widget preview, then tap **+ Add** below it. Other launchers may show a different confirmation. On launchers that support reconfiguration, long-press the widget and use the edit control to change its style later.
- Flourish Supporters also get calligraphy fonts (Great Vibes, Dancing Script, Allura and Parisienne), Playfair Display and Lora, three more widget sizes (**Compact**, **Strip** and **Large**), five themes, centered text and an option to hide the date. Other people see a short note on those options and the free widget is unchanged. If Supporter access ends, existing widgets fall back to the free choices. The fonts are bundled under the SIL Open Font License, and each license is in `app/src/main/assets/font-licenses`.

## Try the prayer wall locally

Use Node.js 22, the Firebase CLI and a Play-enabled Android emulator. Do not use a production Firebase project or `google-services.json` for this test.

```powershell
npm ci --prefix functions
firebase emulators:start --project demo-flourish --only auth,firestore,functions
```

In another terminal:

```powershell
.\gradlew.bat :app:installDebug -PflourishEmulators=true
$env:FLOURISH_EMULATOR_TEST = "1"
npm test --prefix functions
Remove-Item Env:FLOURISH_EMULATOR_TEST
```

With only the disposable Android emulator connected, `.\gradlew.bat :app:connectedDebugAndroidTest -PflourishEmulators=true` also toggles that emulator offline and back online to test the actual WorkManager outbox.

Create an account in the app and find the verification link in the Firebase Auth emulator. Sign in, set your community name and queue a request with the Android emulator offline. Reconnect and refresh. The request should move from **Queued** to **Awaiting review**. A moderator can publish it. Try marking it prayed from a second account and check what appears under **Who prayed for you** with town or city sharing off and then on. The backend test also covers moderator applications, approval, rejection and claim refresh without manual account setup.

## Architecture and offline behavior

- `domain` holds curated recommendations, two weeks of rotating devotionals, seasonal and tradition-aware Supporter journeys, on-device Faithfulness Review and the Thanksgiving prompt policy. Free-text personalization is rule-based and never leaves the device.
- `data` exposes Room as the source of truth for mutable app data. The indexed, read-only World English Bible (WEB) and King James Version (KJV, 1769 text with deuterocanon) are bundled in separate SQLite databases. Choose either edition in the Bible tab. Both work offline. No modern licensed translation is included. To regenerate an asset, download the [WEB archive](https://ebible.org/Scriptures/eng-web_vpl.zip) or [KJV archive](https://ebible.org/Scriptures/eng-kjv_vpl.zip), then run `python tools\seed_scripture.py archive.zip --version web` or `python tools\seed_scripture.py archive.zip --version kjv`. eBible.org identifies the KJV as public domain outside the UK and notes a UK printing-rights caveat.
- The journal and Bible annotations are device-only. They are not backed up to Firebase. The network outbox is for community and mentorship actions, not private material.
- Community writes commit their optimistic UI changes and outbox rows in one Room transaction. Network-constrained WorkManager jobs retry with exponential backoff. The server deduplicates operation IDs, caps daily mutations and stores one prayer per member per request. Signed-in users see their own queued items and cached wall. Who-prayed details require a fresh network check so cached town or city details are not shown after consent changes.
- Callable Functions mediate all Firestore data access. The client never writes directly to Firestore, so there is no second client persistence queue to reconcile with Room. Functions project permitted fields, review posts before listing them and require server-issued moderator claims. Verified community members can request moderator access from the prayer wall. Existing moderators approve or decline requests in **Moderation tools**; approvals set the claim server-side and require the new moderator to sign in again. Declined applicants can reapply after 30 days.
- Play subscriptions (`flourish_plus`, reframed as Flourish Supporter) and one-time gifts (`flourish_sponsor_month` and `flourish_support_gift`) are verified server-side when signed in, with sponsored months funded through a shared Sponsored Access pool. Offline Supporter access ends at the earlier of the subscription expiry and the last server check plus 24 hours. Mentorship requests can queue offline, but assignment and approved external booking need connectivity.
- Supporter adds a personalized hub: the next journey day to continue (tradition-aware), a practice streak, reflections suggested from your journal tags and unanswered prayers (matched on device), a Faithfulness Review with a monthly chart, and a prayer circle. Everyone sees how many people prayed on every wall request. Supporters also see who prayed (avatars on every request, names on tap, never a town or city). Only the author sees a prayer town or city, and only if the praying member opted in. Counts come from a `prayerCount` field kept on each post by the `submit` function, and the `prayerPeople` and `prayerReceipts` callables enforce the Supporter check server-side.
- Avatars use the first and last initials on a color derived from the name, so one person looks the same on every screen. A member can show their Google account photo (the server copies only a plain HTTPS photo URL from the verified Auth account or its sign-in provider). Supporters can instead upload their own photo: the app crops it to a 96 px square JPEG of at most 6 KB and the `profile` callable stores it as a data URL on the member document, so no Storage bucket, CDN or extra billable service is needed and the photo works offline once synced. Only the owner account, whose verified email matches `OWNER_EMAIL` in `functions/.env` (not committed, create it on each machine that deploys), receives Supporter without a subscription through a stored `plus/{uid}` grant. Moderator applicants must already be Supporters.
- Background refresh runs every 12 hours and opening the Wall refreshes only when the last refresh is older than 5 minutes, which keeps Firestore reads and function calls low. Pending actions still send as soon as a connection exists.

## Before production

Keep Firebase configuration, environment files and signing credentials local. Git ignores `app/google-services.json`, so download it separately for each checkout that needs a live Firebase project.

To enable **Sign in with Google** on Android, add the signing certificate's SHA-1 to the Firebase Android app, enable Google in Firebase Authentication and download a fresh `google-services.json` into `app`. Use `.\gradlew.bat :app:signingReport` for a local debug build and the Play app signing certificate for builds installed from Google Play. Rebuild and test both Google and email sign-in. Without the Google OAuth configuration, the app continues to show email sign-in.

1. Create a separate Flourish Firebase project and Firestore database. Register Android package `app.flourish.prayer`, place its `google-services.json` in `app` and enable Email/Password sign-in plus email verification. Deploy from this folder with `firebase deploy --project YOUR_FLOURISH_PROJECT --only firestore,functions`.
2. Use the Firebase Admin SDK in a trusted environment to assign `moderator: true` as a custom claim to the initial trusted moderator. After that, verified community members can submit requests from the prayer wall and existing moderators can approve or decline them in **Moderation tools**. Approvals preserve existing custom claims and are recorded with their reviewer. Moderators must sign in again after receiving the claim. Administrators should verify mentor identity, references and safeguarding training before creating `mentors/{uid}` with `alias`, `verified: true` and an approved HTTPS `booking` link. Matching and moderation require actual staff.
3. In Play Console, configure `flourish_plus` with monthly (`P1M`) and annual (`P1Y`) recurring base plans, plus one-time consumable products `flourish_sponsor_month` and `flourish_support_gift`. Enable the Google Play Developer API and give the Functions runtime service account the required Play Console permissions. Test purchase, restore, cancellation and expiration on an internal testing track. Add Real-time Developer Notifications for faster entitlement revocation and decide how to handle subscriptions after account deletion.
4. Publish the [Flourish Privacy Policy](docs/privacy/index.html) and the community and account deletion pages. To host the policy, open the repository's **Settings > Pages**, choose **Deploy from a branch** and select the branch and `/docs` folder. After GitHub Pages publishes the site, open `privacy/` under the site URL and add the full HTTPS URL to the Play Console privacy policy field. Review prototype rules and callable authorization, enable abuse monitoring and choose an App Check rollout. Review the devotional content with representatives of the supported traditions and establish an editorial update schedule. Add Play Store listing materials and sign the release bundle before publishing.

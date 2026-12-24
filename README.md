# Off-Line

A grocery list for Android that keeps working when the signal doesn't.

Everything is saved on the phone first. If you log in, it is also kept in your account, and changes made offline are sent by themselves later. You can use the whole app without an account.

## What it does

- **Lists.** Several lists, each with a name, colour, picture and budget. Copy, archive, delete with undo, search, and sort by aisle, name, newest or your own order by dragging.
- **Items.** Type `2 kg rice 110` and it reads the amount, unit, name and price. Aisles you can edit, notes, brands, photos, and suggestions from what you bought before.
- **Shopping mode.** Tick items off by aisle with a running total. Change the amount or price at the shelf, mark something as not found, add on the spot. What you don't buy stays on the list. Closing the app loses nothing.
- **Budget, prices and spending.** A warning before the limit, the last price at each store, price history, and spending by month and aisle.
- **Pantry and recipes.** What is at home, what is running low, best before dates. A recipe goes on a list without the things you already have.
- **Sharing.** Send a list as text, or as a file another Off-Line user can open.
- **Settings.** Account, light and dark, text size, shopping mode, units, currency, budget, reminders, photos, sync, and exporting, importing and deleting your data.

## Build it

You need JDK 17 or newer and the Android SDK with platform 34.

```
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest    # unit tests and screen tests, no phone needed
./gradlew lintDebug
./gradlew assembleRelease      # shrunk with R8, unsigned
```

The release build is not signed. Sign it with your own key and keep that key out of this repository.

To draw every screen to `app/build/shots` (light, dark, a small phone and large text):

```
./gradlew testDebugUnitTest --tests '*ShotTest*' -Doffline.shots=true
```

## Publish the Firebase rules

Publish the rules **before** giving anyone version 2. The app saves to new places in Firestore, and the old rules refuse them. Until then the app still works on the phone, but shows "Didn't sync".

```
npm install -g firebase-tools
firebase login
firebase deploy --only firestore:rules,storage --project <your project id>
```

To test the rules on your computer first. This uses the Firebase emulators and never touches a real project:

```
cd rules-tests
npm install
npm test
```

## What is stored where

**On the phone**

| Where | What |
| --- | --- |
| `offline_guest.db` | Lists, items, past lists, pantry, recipes and aisles, without an account |
| `offline_u_<account>.db` | The same for each account, plus the profile and what still has to sync |
| `files/photos/` | Photos, with the place and time removed |
| `settings` (DataStore) | Every choice in Settings. These stay on the phone |

Android backups are off for all of it.

**In the account (Firestore and Storage)**

| Where | What |
| --- | --- |
| `users/{uid}` | Name, birthday, contact number, email, name of the picture |
| `users/{uid}/lists`, `items`, `aisles`, `pantry` | One document for each row |
| `users/{uid}/trips`, `recipes` | One document each, with its items inside |
| `images/{uid}/` in Storage | Photos and receipts |

Only the owner can read or change any of it. See `firestore.rules` and `storage.rules`.

Prices are whole cents. Each document has `updatedAt` (when the person changed it) and `syncedAt` (set by the server). If the same thing changes on two phones, the later `updatedAt` is kept. Deleted rows leave a small marker, so the deletion reaches the other phones too.

## Moving from version 1

Version 1 used `users/{uid}/currentList` and `users/{uid}/pastLists`. The first time somebody logs in with version 2:

1. Both are read and copied to the phone, under ids made from the old ones, so copying twice cannot make doubles.
2. The copies are sent to the new places.
3. Only when all of them have been accepted is `migratedAt` written on `users/{uid}`, so it does not happen again.

The old documents are never changed or deleted, unless the person deletes their account. Items added later with version 1 do not appear in version 2.

## Where things are in the code

`app/src/main/java/com/kua/miguel/mobdeve/s11/argamosakuamp/`

- `domain`: units, prices, sums and quick add. Plain Kotlin.
- `data`: the Room database, everything the app can do to it (`Store`), settings, photos and files.
- `cloud`: the account, behind the `Cloud` and `Auth` interfaces, and the sync itself (`SyncEngine`).
- `notify`: reminders and syncing in the background.
- `ui`: the Compose screens. `Theme` and `Kit` hold the design.
- `Graph`: puts the parts together.

## Licences

The fonts are Hanken Grotesk and Inter, both under the SIL Open Font License. The texts are in `app/src/main/assets/licenses` and in the app under Settings, About.

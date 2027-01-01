# صلاة (Salat)

An offline Android app, in Arabic, to track the five daily salats with the times of each Tunisian governorate.

| Part | Where |
|---|---|
| Salat times and sun position | `PrayerTimes.kt` |
| Data on the phone (SQLite) | `Store.kt` |
| Main screen and calendar | `DayScreen.kt`, `Calendar.kt` |
| Dashboard | `DashboardScreen.kt` |
| Users, default user, dashboard users, governorate, reminder time | `SettingsScreen.kt` |
| Daily reminder | `Reminder.kt` |
| Background | `Sky.kt` |
| Home screen widget | `SalatWidget.kt` |

## Salat times

Calculated on the phone with the method of the Tunisian meteorological institute (INM).
Checked against a sample of the 2027 times on [meteo.tn](https://www.meteo.tn/fr/heures-prieres), for all 24 governorates: never more than one minute apart.

## Build

```
./gradlew testDebugUnitTest assembleRelease
```

To sign with your own key, add a `keystore.properties` file with `storeFile`, `storePassword`, `keyAlias` and `keyPassword`.
Without it the release build is signed with the local debug key, for testing only.

The font is [El Messiri](https://github.com/Gue3bara/El-Messiri), under the SIL Open Font License 1.1.

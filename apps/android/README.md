# Smart Dukaan Android

Native Kotlin/Compose, Room and WorkManager client of the same `/api/v1` Spring API. No embedded demo backend or seeded transactions. The API URL defaults to an intentionally invalid HTTPS hostname.

## Build

Java 21, Android SDK 35; dependency downloads require Google Maven/Maven Central access.

```sh
./gradlew -PAPI_BASE_URL=https://your-approved-api.example/api/v1/ assembleDebug testDebugUnitTest
./gradlew -PAPI_BASE_URL=https://your-approved-api.example/api/v1/ assembleRelease
```

Replace the example with the approved HTTPS endpoint; never commit credentials. Signing requires `ANDROID_KEYSTORE_PATH`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD` (see Gradle). Without signing variables, release output is unsigned. CI publishes outputs only when compilation succeeds. Debug/release APK builds, release lint and unit tests passed in [CI run 47709779478](https://github.com/reyyanking110/SmartDukaan/actions/runs/47709779478); download the `smart-dukaan-android-builds` artifact there. The unsigned release uses the invalid placeholder endpoint unless rebuilt with configuration. Physical installation has not been tested.

## Operation and limits

Invitation login and forced password change use real server sessions. Select a permitted branch, load catalog online, and register a device before offline billing. Room persists invoice payloads and WorkManager retries the same UUID. Pending/conflict invoices are not final server receipts. Uninstall/clear-data can destroy pending invoices: resolve/export through an approved operational procedure first.

Camera scanning uses Google Code Scanner (Play services required). USB Printer Class and paired classic Bluetooth SPP adapters send actual ESC/POS bytes. Bluetooth permission must be granted on Android 12+. Android system print offers PDF receipts; direct printer output is English ASCII. These are transport implementations, not device compatibility certifications. No printer, scanner or cash drawer has been physically tested.

The app disables platform backups and cleartext networking. Local offline storage is not additionally encrypted; require OS/device encryption and screen lock. Background sync cannot guarantee stock availability while disconnected, nor immediately learn server-side account revocation without connectivity. Full lifecycle/permission/device-loss testing remains mandatory.

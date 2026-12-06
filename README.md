# ApexBid — Electrical Estimates, Invoices & Field Operations (Android)

Android application built with **Kotlin + Jetpack Compose** for residential and commercial electrical contractors. Designed for offline-first field work with bilingual **English / Spanish (EN/ES)** support.

---

## Key Features

* **Quotes & Invoices:** Multi-service estimates with customizable hours (0.25h steps), base/extra materials, tax/permits, minimum visit toggle, digital customer signature, and up to 6 job-site photos.
* **Bilingual Electrical Catalog:** 166 unique residential and commercial electrical services (`ServiceCatalog.kt`) in English and Spanish across 4 categories.
* **PDF Generation & Sharing:**
  * Customer-facing **Estimates & Invoices** (`QuotePdf.kt`) with company logo, itemized pricing, scope of work, photos, signature, and customizable payment schedule footer.
  * **Work Orders / Time & Material (T&M)** sheets (`WorkOrderPdf.kt`) for Invoice, Proposal, Contract, and Change Order.
  * **Financial & Operations Reports** (`BusinessReportPdf.kt`) by period (week, month, 6 months, all time).
* **2-Week Schedule & Route Optimization:** Manage daily visits, parse client SMS/WhatsApp messages automatically, send "On the Way" ETA SMS, and launch optimized multi-stop routes in Google Maps.
* **Appointment Reminders:** Configurable advance notifications for today's appointments with tap-to-open support and automatic rescheduling after device reboot (`BOOT_COMPLETED`).
* **NEC Field Tools:** Single-gauge and mixed-gauge Conduit Fill tables (EMT, PVC Sch 40/80, RMC, Liquidtight), 1-Phase Voltage Drop calculator, and Blueprint/Plan Image Estimator.
* **Local-First Storage & Backup:** Room SQLite database (v5) for clients, quotes, and appointments, plus JSON export/import backup.

---

## Tech Stack

* **Language & UI:** Kotlin 2.0.21, Jetpack Compose (Material 3), Compose BOM `2024.12.01`
* **Database:** Room `2.6.1` with KSP (`2.0.21-1.0.28`)
* **Android SDK:** `compileSdk 35`, `targetSdk 35`, `minSdk 26`
* **Build System:** Gradle `8.9`, Android Gradle Plugin `8.7.3`, JDK `17`

---

## Security & Signing Configuration

Signing keys and credentials are never stored in the repository (`*.jks` and `*.keystore` are git-ignored). Release builds have R8 minification and resource shrinking enabled (`isMinifyEnabled = true`, `isShrinkResources = true`), `android:allowBackup="false"`, and restricted `FileProvider` paths.

To sign APKs via GitHub Actions, configure these repository secrets under **Settings → Secrets and variables → Actions**:

| Secret Name | Description |
| :--- | :--- |
| `APEXBID_KEYSTORE_BASE64` | Base64-encoded `.jks` keystore file |
| `APEXBID_STORE_PASSWORD` | Keystore password |
| `APEXBID_KEY_ALIAS` | Signing key alias |
| `APEXBID_KEY_PASSWORD` | Signing key password |

---

## Cloud Build (GitHub Actions)

Workflow file: `.github/workflows/android-apk.yml` (runs on push to `main`/`master` or manual `workflow_dispatch`).

1. Open the **Actions** tab in GitHub.
2. Select **Build Android APK** → **Run workflow**.
3. Once completed, download the **`ApexBid-apk`** artifact and extract `ApexBid.apk` to install on Android.

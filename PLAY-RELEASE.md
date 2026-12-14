# Pulse 3.1 — Google Play release candidate

Implemented: target API 36, unsigned release AAB, release lint gate, data-management controls, user-editable dated weights/status/journal/check-in, local sensor/observation read and delete, credential deletion and Android full data erase route. Health observations and timestamps are not manually falsified. Data held by Garmin or Health Connect is not deleted by clearing Pulse. Recent observation viewer is capped at 200; all can be cleared. Provider imports can repopulate local data. Settings backup excludes personal journal and weight history.

## Required before Play submission
- Confirm current Play requirements in Play Console; this source change alone does not certify compliance.
- Create private repository; inspect existing public history and rotate any exposed secrets.
- Configure a separate upload key, Play App Signing, and test update/migration on actual devices; debug APK signing is not production signing.
- Complete health apps declaration, permissions review, privacy policy hosted at an accessible URL, Data safety disclosures, testing track and store listing. Review sharing health information with all configured recipients and phone usage access.
- Run instrumented tests on target Android versions, verify permissions, scheduling, Gmail SMTP/partial delivery, delete/reset, accessibility and data retention.
- Implement and test Play Billing, server-backed entitlement verification, purchase restoration and subscription lifecycle before charging. No billing or entitlement functionality is active.

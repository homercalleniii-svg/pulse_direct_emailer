# PulseBrief Build 39 — privacy and release gates (draft)
Approved product direction, 2026-12-14. This is an engineering specification, not a published privacy policy, legal opinion, or certification. Implementation and verification are pending.

## Required behavior
- Local-first storage; inventory actual data, credentials, backups, logs, caches, and network transfers. Protect sensitive records at rest using reviewed platform-backed encryption and exclude private material from inappropriate backups.
- Obtain separate, affirmative collection and outbound sharing consent; record scope, version, time and withdrawal. Existing users must explicitly authorize recipient profiles before automated sharing under the new system.
- Per-recipient field allowlist, default deny. Medication, notes and journal private by default. Render email and image from the same approved field selection; no other recipient addresses in a message. No sends when no approved, usable data remains.
- Disable future sends immediately upon revocation, recheck authorization at dispatch/retry, and disclose that already delivered email/images cannot be recalled. Recipients should be able to opt out.
- User-controlled local deletion/export, including new hydration, medication, food, workout and check-in data. Prevent resurrection of deleted cached records; explain upstream copies and previously exported data.
- No health data in analytics, crash reports or referral URLs; synthetic Lab isolated from production data, recipients, and transport. No real sends during tests.
- In-app plain-language privacy disclosures before collection/sharing, privacy policy access from settings, wellness-only and non-emergency-use disclosures. Ordinary email may be stored or forwarded by providers/recipients and is not necessarily end-to-end encrypted. No medication dosing advice or diagnostic promises.
- No advertising use or sale of health information as a product requirement; validate SDKs and subprocessors before making public claims.

## Acceptance tests (required, not yet run)
1. No consent, withdrawn consent, missing profile, empty mask, or unknown field: no outbound disclosure.
2. Different parent/partner/coach profiles cannot leak fields or addresses across envelopes, including retries and snapshots.
3. Unselected medication and journal fields never appear in a share artifact; missing or insufficiently supported values omitted.
4. Delete/export, upgrade from Build 38, backup/restore, process death, and queued-job revocation tested; no silent data loss.
5. Synthetic Lab cannot access real data or send network mail; debug/analytics logs contain no personal health content.
6. Device and accessibility tests for disclosures, consent and deletion; verify actual email transport and storage security independently.

## Commercial publication gate
Qualified US privacy counsel and security review of actual implementation, data flows, privacy policy, consent, applicable FTC Health Breach Notification Rule and state consumer-health/privacy laws, Google Play health/data safety requirements, Health Connect data-use terms, incident response and breach reporting. Determine HIPAA applicability based on actual covered-entity/business-associate relationships; no HIPAA-compliant marketing claim without substantiation. Review any proposed relay and service-provider contracts; do not claim zero retention until verified. Brand clearance and billing obligations also pending. Current legal and platform requirements require independent verification.

# PulseBrief Build 39 — approved product scope (2026-12-14)
Working branch: build39-accountability. Not a release certificate. Preserve Build 38 app ID, signing compatibility, settings and existing records. No public release or merge before verification.

## Eight core features
1. Scheduled, user-authorized email wellness briefings (not emergency or clinical monitoring).
2. Text/image snapshot with matching selected fields; preview, copy, save and share. No implicit sharing.
3. Hydration: timestamped one-tap glasses, editable volume and daily target; default eight approximately 8-US-fl-oz glasses, explicitly a configurable convenience default, not medical advice.
4. Medication: factual timestamped user-confirmed logs, optional reminders, taken/skipped/unrecorded distinct, duplicate tap protection, last recorded time, edit/delete audit, never dosing advice. Secondary tracking only; safety tests and legal review required.
5. Manual meal journal, optional calorie/protein fields; nutrition database deferred to Build 40.
6. Manual gym/swim/activity logs including sets, reps, load, duration, distance and supported Health Connect imports; avoid double-counting.
7. On-demand one-tap turtle-to-rabbit energy self-report, optional separate mood indicator; no unsolicited prompts by default. Label sensor vs self-report vs estimate; suppress missing or unsupported estimates, omit coin-flip confidence or lower. Confidence percentages only if justified.
8. Trusted-recipient field profiles, explicit collection and sharing consent, isolated envelopes, private sensitive fields by default. Master pause prominently accessible and free; stop all automated sends and retries without deleting tracking, schedules or settings. No automatic transmission of data collected during pause without explicit historical-sharing approval.

## Outbox
Encrypted persistent queue; default send every eligible historical briefing chronologically once online, not only newest; configurable retry window (24 hours proposed default). Preserve scheduled and observation times and label delayed delivery. Recheck recipient identity, current permission, field scope and master pause immediately before dispatch. Prevent duplicates where possible; distinguish uncertain transport outcome and require review instead of blind resend. Expired/failed local history; no guarantee of delivery or receipt. Physician recipients require appropriate agreement and secure workflow, not implied active monitoring.

## Device independence
Manual operation without watch; Health Connect first, existing supported Bluetooth heart-rate sources, future validated Bluetooth pulse-ox and authorized vendor APIs or file imports. Configurable per-metric preferred sources, provenance, timestamps, quality and deduplication. Never invent missing values. Overnight pulse-ox model pending user identification.

## Navigation
Keep Today dashboard concise, Tracking grouped by hydration/medication/food/workouts/check-in, Briefings for recipient profiles/schedule/outbox/snapshots, Settings for devices, data management, privacy and diagnostics; preserve trends/journal via clearly discoverable routes. Maintain accessibility and existing functions. No Compose rewrite required in Build 39.

## Revised roadmap
39 functionality and private testing; 40 nutrition database/barcode and experimental photo estimates (user confirmation); 41 onboarding wizard; 42 Meridian visual polish; 43 commercial release readiness. Pricing hypothesis $4.99/month or $34.99/year, privacy never paywalled. Brand clearance and legal/privacy review before public distribution.

## Quality gate
Run existing and new tests, release lint, APK signing verification, actual update/migration, offline/reboot/permission/pause/duplicate tests, synthetic Lab isolated from real data and network, physical Garmin and no-wearable tests. Do not claim test counts or release status without results. Current policy classes are foundations only, not UI/storage/transport integration or a finished APK.

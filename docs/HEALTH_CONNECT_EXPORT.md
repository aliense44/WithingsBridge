# Health Connect export

This document describes exactly what Withings Bridge writes to Health Connect, how values are converted and
validated, how duplicates are avoided, and what the user can expect to see in Samsung Health.

## Sources

- Health Connect record types and units: [Android health and fitness data types](https://developer.android.com/health-and-fitness/guides/health-connect/plan/data-types).
- Samsung Health synchronisation of Health Connect data: [Samsung Health and Health Connect](https://developer.samsung.com/health/blog/en/accessing-samsung-health-data-through-health-connect).
- Withings measurement semantics: [Withings developer documentation](https://developer.withings.com/llms.md).
- Body-composition inputs and Athlete mode: [Withings body-composition accuracy](https://support.withings.com/hc/en-us/articles/14294741981585-Body-Smart-Body-Composition-Accuracy-Issues).

## Exported record types

| Stored value | Health Connect record | Conversion | Validity rule | Rounding |
|---|---|---|---|---|
| `weightKg` | `WeightRecord` | kilograms | > 0 | 3 decimals (gram) |
| `bodyFatPercent` (direct or derived) | `BodyFatRecord` | percentage | 0–100 | 1 decimal |
| `leanMassKg` (direct or derived) | `LeanBodyMassRecord` | kilograms | > 0 | 3 decimals |
| `boneMassKg` | `BoneMassRecord` | kilograms | > 0 | 3 decimals |
| `waterMassKg` | `BodyWaterMassRecord` | kilograms | > 0 | 3 decimals |
| `heartRateBpm` | `HeartRateRecord` | whole bpm, 1-second sample | 1–300 | integer |
| `basalMetabolicKcalPerDay` | `BasalMetabolicRateRecord` | watts = kcal × 4184 / 86400 | > 0 | none |
| height-history event valid at measurement time | `HeightRecord` | metres = cm / 100 | 30–300 cm | 2 decimals via cm |

Values outside these ranges are not written. The record type is reported in the export diagnostics as an invalid
value, and the local measurement is left untouched.

There is no Health Connect record type for muscle mass, visceral fat, metabolic age, vascular age, pulse wave velocity
or BMI, so these values remain local only. They are never substituted with a different record type: fat mass is not
exported as body-fat percentage, visceral fat is not exported as BMI, and metabolic age is not exported as a real age.

## Direct versus derived values

A value reported by the scale always wins. If the scale sends fat ratio (type 6) or fat-free mass (type 5), that exact
value is exported. Only when the scale omits one of them does the app derive it from weight and fat mass:

- derived body fat = fat mass / weight × 100, rounded to one decimal;
- derived lean mass = weight − fat mass.

At most one record of each type is created per measurement, so a direct and a derived value can never both be written
for the same weigh-in. The client record id makes the provenance explicit:

- `…_fat` / `…_lean` for values reported by the scale;
- `…_fat_derived` / `…_lean_derived` for app calculations.

Health Connect has no free-text provenance field, so this suffix plus the local `bodyFatPercentDerived` /
`leanMassDerived` flags and the UI badge are the available provenance signals. The local flags are never overwritten
by the app's own calculation.

## Stable ids, retries and duplicates

Every record uses a stable `clientRecordId` derived from the stored measurement id (the first 52 characters plus a
per-type suffix). Health Connect treats an insert with an existing client record id as an update, so retrying an
export or syncing the same weigh-in again does not create a second record.

Height uses a separate identity: one record per genuine height-history event, `height_<event id>`. The event id is
stored in the local database and does not depend on the profile name, so renaming a profile does not create a second
record. A sequence such as 175 cm → 176 cm → 175 cm produces three distinct events and three distinct records; the
restored 175 cm event does not overwrite the first one. The record time is the event's real effective time, not the
time of whichever measurement triggered the export.

`CLIENT_RECORD_VERSION` is `2`. It was raised because the mapping changed in this release: derived body fat and lean
mass may now be written, height records were added, and values are validated and rounded. Raising the version makes
Health Connect replace older records instead of keeping stale data.

## Height history

The profile stores its current height plus a history of height changes with the time each became effective. A
measurement is interpreted with the height valid at its own timestamp, so historical BMI does not change when the
user edits today's height.

Clearing the height is stored as a dated history entry with no value, so later measurements are not given an
outdated height while older BMI values keep the height that actually applied. Restoring a previously used value
creates a new event; it does not reuse the old event identity. Automatic profile changes from scale measurements are
not performed. Height is only changed by the user.

### Migrated baseline height

Version 4 databases stored only the current profile height. Migration 4 to 5 inserts that value into the history at
the profile's existing `createdAtMillis`. That timestamp is real data from the old database, not an invented date.
No historical height timestamp exists for measurements older than the profile record, so those measurements use the
earliest known event (the migrated baseline) for BMI as a documented best effort. The exported `HeightRecord` is
dated at the baseline's effective time, never at a fabricated per-measurement date. If a profile has a height but no
history event at all, no height record is invented.

## Historical re-export

Measurements exported by an older app version may already be marked as exported even though they could not contain
derived body fat, derived lean mass or height. They are deliberately skipped by the normal pending queue. Settings
therefore offers an explicit **Backfill historical export** action.

The action selects only measurements whose stored export mapping generation is older than the current one, and only
when the profile still has export consent, the measurement is approved and it is not a guest. It requeues those rows
and runs the normal export. Records already written with the same stable ids are updated by Health Connect's upsert
semantics; newly supported records are added once. Repeating the action after a successful export is a no-op because
the mapping generation is now current. Measurements written by the current mapping are never selected, and the
backfill cannot touch an unrelated measurement.

## Permissions

The manifest declares write and read permissions for weight, body fat, lean body mass, bone mass, body water mass,
heart rate, basal metabolic rate and height. Read permissions are used only by the explicit read-back verification;
they are not required for export. Optional activity context uses a separate set: `READ_STEPS`, `READ_EXERCISE` and,
only when the user selects a 90-day window and the current Health Connect feature API reports history support,
`READ_HEALTH_DATA_HISTORY`. History is not requested during setup or a normal 7/30-day read. Activity never requests
background-read permission and does not use or alter the scale export permissions.

`HeightRecord` support was added together with `WRITE_HEIGHT` and `READ_HEIGHT`. A user who granted permissions
before this version must grant the new height permission; until then, height is reported as skipped for a missing
permission and the rest of the measurement can still export.

## Activity context is separate

The optional activity view does not export or modify anything. It reads only explicitly mapped Health Connect sources,
using filtered aggregation for steps and filtered exercise sessions for a user-selected 7/30/90-day window, then shows
descriptive totals. Steps are not summed from raw
intervals by the app, and exact duplicate exercise intervals are counted once. The packaged client has no
`ActivityIntensityRecord`, so moderate/vigorous minutes are not reported. Activity is observational context only; it
never changes BMI, Gallagher, FMI/FFMI or VFI thresholds and is attributed only through explicit source-and-record-type
mappings. Sources that cannot be separated by the read API remain app-level or unassigned. Optional platform
device-source metadata may label a provider or identify a separate filterable source only when its exact synthetic
package is also observed in readable records; unsupported runtimes and partial responses keep the data-origin fallback,
and no synthetic package is hardcoded. Missing steps or exercise permission limits only that record type, and a source
scan preserves mappings for a type it could not scan. See [reference ranges](REFERENCE_RANGES.md) and [privacy](PRIVACY.md).

## Export diagnostics

Each export writes a redacted diagnostics line with:

- `analyzed` – measurements re-read and checked under the export lock;
- `params` – distinct Health Connect parameters detected before permission filtering;
- `prepared` – records the mapper could build, including ones later skipped;
- `saved` – records Health Connect confirmed as inserted;
- `skipped_missing_permission` and `missing_types` – records not written and which record types are missing a grant;
- `invalid_values` – record types rejected because the value was not physically plausible;
- `failure_reasons` – exception class names for failed writes (for example `SecurityException`);
- `readback` – for a manual export, how many of the sampled record types were read back successfully.

The manual export samples at most ten exported measurements for read-back, so verification stays bounded. A
successful insert is reported as "saved"; it is not described as verified in Samsung Health. Read-back can lag behind
the write, and Samsung Health visibility depends on its own sync, so the app never claims a Samsung Health result it
did not observe.

## What Samsung Health shows

According to Samsung's published compatibility table, Samsung Health imports Weight, Body fat, Basal metabolic rate,
Height and Heart rate from Health Connect. Lean body mass, bone mass and body water mass can be present in Health
Connect without appearing in Samsung Health. This is a limitation of Samsung Health, not of the export: the records
are still written and can be read by Health Connect-compatible tools.

## Not claimed

- No test on a physical Samsung Galaxy S23 Ultra was performed as part of this change. The manual verification steps
  are listed in the release notes / final report.
- Health Connect visibility is not the same as Samsung Health visibility; each is checked separately.
- The app does not implement or approximate Withings Precision Technology.

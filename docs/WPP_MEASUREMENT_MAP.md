# WPP measurement map (WBS13)

This document records what Withings Bridge decodes from the WPP payload of a Withings Body Smart (WBS13), what it does
with each value, and what remains unconfirmed. It is deliberately conservative: a value is only described as
"reported by the scale" when it arrived as its own WPP type.

## Sources

- Withings measurement type IDs and units for weight, fat-free mass, fat ratio, fat mass, muscle mass, hydration,
  bone mass and pulse wave velocity: [Withings developer documentation](https://developer.withings.com/llms.md) and
  the [notification content reference](https://developer.withings.com/developer-guide/v3/integration-guide/public-health-data-api/data-api/notifications/notification-content/).
- Visceral fat, BMR, vascular age and the Body Scan-only types (158, 159, 167, 196, 229): [Withings available data points](https://developer.withings.com/developer-guide/v3/integration-guide/onsite-mode/data-api/all-available-health-data-body-scan/).
- Height as measurement type 4 in metres: [Withings Measures model](https://developer.withings.com/openapi.yaml).
- Body-composition requirements (height, sex, age, Athlete mode) are inputs of the Withings body-composition
  algorithm, not values the scale transmits: [Withings body-composition accuracy](https://support.withings.com/hc/en-us/articles/14294741981585-Body-Smart-Body-Composition-Accuracy-Issues).
- The unofficial protocol documentation used to cross-check type IDs:
  [withings-local protocol notes](https://github.com/pierosavi/withings-local/blob/main/docs/protocol.md) and
  [measure-type reference](https://github.com/nampacx/NampacX-Health-Web-Dashboard/blob/main/.claude/skills/withings-api/references/measure-types.md).

## Decoded values

WPP values are stored as `value × 10^exponent`. The decoder keeps the original type, raw value and exponent in
`rawValues` and maps the following types:

| Type | Meaning | Stored field | Used for | Health Connect |
|---|---|---|---|---|
| 1 | Weight (kg) | `weightKg` | display, BMI, derived fat % and lean mass | Weight |
| 5 | Fat-free (lean) mass (kg) | `leanMassKg` | display | LeanBodyMass |
| 6 | Fat ratio (%) | `bodyFatPercent` | display | BodyFat |
| 8 | Fat mass (kg) | `fatMassKg` | display, source for derived values | not exported directly |
| 11 | Heart rate (bpm) | `heartRateBpm` | display | HeartRate |
| 76 | Muscle mass (kg) | `muscleMassKg` | display only | no record type |
| 77 | Hydration / water mass (kg) | `waterMassKg` | display | BodyWaterMass |
| 88 | Bone mass (kg) | `boneMassKg` | display | BoneMass |
| 91 | Pulse wave velocity (m/s) | raw only | not displayed | no record type |
| 155 | Vascular age (years) | `vascularAgeYears` | display only | no record type |
| 158, 159, 167 | Nerve Health Score (feet) | raw only | not displayed | no record type |
| 170 | Visceral fat index | `visceralFatIndex` | display only | no record type |
| 196 | Nerve Response Score | raw only | not displayed | no record type |
| 226 | Basal metabolic rate (kcal/day) | `basalMetabolicKcalPerDay` | display | BasalMetabolicRate |
| 227 | Metabolic age (years) | `metabolicAgeYears` | display only | no record type |
| 229 | Electrochemical skin conductance | raw only | not displayed | no record type |

Type 91 is retained but not surfaced because the current UI has no PWV metric. Types 158, 159, 167, 196 and 229 are
kept in `rawValues` so a future decoder can use them without another protocol change. Type 227 is decoded because the
existing app already displayed it; Withings' official public tables reviewed for this audit do not list it, so it is
treated as an unofficial mapping and is never exported.

Every unknown measurement-value type inside `StoredMeasureData` stays in `rawValues` and is reported by `MeasurementMapper.unknownTypes`. Unknown WPP TLV object types are separately retained in `ParsedMeasurements.rawObjects` for the stored-list parse; neither namespace should be confused with the other.

## Derived values

The scale does not always send fat ratio or fat-free mass. When it sends weight and fat mass, the app computes:

- body-fat percentage = `fatMassKg / weightKg × 100`
- lean mass = `weightKg − fatMassKg`

These are arithmetic identities, not a reimplementation of Withings Precision Technology. They are computed only when
weight is greater than zero and fat mass is non-negative and not greater than weight; otherwise no value is produced.
A value reported directly by the scale always takes precedence, and the `bodyFatPercentDerived` / `leanMassDerived`
flags record which case applied. Derived values are labelled in the UI and exported with a distinct Health Connect
client record id (see [HEALTH_CONNECT_EXPORT.md](HEALTH_CONNECT_EXPORT.md)).

## Stored-measurement extension objects

The stored-list parser now retains every TLV object in `ParsedMeasurements.rawObjects`, including its numeric type,
payload index, byte offset and original value bytes. This is a separate namespace from measurement-value type IDs in
the `StoredMeasureData` object: an unknown TLV object and an unknown measurement type are not interchangeable.

The parser also exposes these observed extension objects on the measurement record while preserving their raw bytes:

| WPP object type | Generated object | Decoded fields | Interpretation |
|---:|---|---|---|
| 299 | `StoredMeasureMetaExtend` | one-byte algorithm value | stored as `algorithm`; meaning beyond the identifier is not inferred |
| 2451 | `StoredMeasureDataExtendPos` | one-byte position | retained as `dataExtendPosition`; meaning not yet established |
| 2489 | `AlgoParam` | signed 16-bit ID and signed 32-bit value | retained in wire order; IDs/values are not interpreted |
| 2530 | `MeasureAttribut` | unsigned 32-bit value | retained as `measureAttribut`; bit-level meaning is not inferred |

This is currently an in-memory parser result only. `MeasurementRepository` and the Room entity do not yet persist these extension fields or the complete `rawObjects` collection, and the BLE client currently records only the object count in its normal diagnostic log. Durable encrypted capture/export is a separate implementation step and is not included in this change set.

The object IDs and field widths above come from the generated object classes in the decompiled Withings application.
Their association with the currently open measurement group follows the stored-list object order parsed by Bridge; the
exact semantic scope of every extension still needs confirmation against a captured WBS13 session and the original
application's grouping logic. Malformed extension values remain available in `extensionObjects` even when their
decoded convenience field is absent.

## What is not implemented

- No proprietary Withings body-composition algorithm is reproduced. The app does not estimate fat mass, muscle mass,
  water or bone mass from weight, age, sex or height.
- Sex, birth date and Athlete mode are not stored. They influence the body-composition result inside Withings before
  the measurement reaches the scale's WPP payload; the Bridge only receives the finished values, so collecting them
  would add sensitive data without changing any computation. No profile age is stored either: the only age values are
  the scale-reported vascular and metabolic age, so there is no fixed age that could drift over time.
- WPP type 4 (height) is not mapped to the profile. The reviewed payloads do not establish that the WBS13 reports a
  user height, and the app must not overwrite profile data from a measurement. If a type 4 value ever arrives, it is
  preserved in `rawValues`.
- BMI is a local, clearly marked calculation from weight and the profile height valid at the measurement time. It is
  never written to Health Connect, which has no BMI record type.

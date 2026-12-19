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

Every unknown type stays in `rawValues` and is reported by `MeasurementMapper.unknownTypes`; nothing is discarded.

## Derived values

The scale does not always send fat ratio or fat-free mass. When it sends weight and fat mass, the app computes:

- body-fat percentage = `fatMassKg / weightKg × 100`
- lean mass = `weightKg − fatMassKg`

These are arithmetic identities, not a reimplementation of Withings Precision Technology. They are computed only when
weight is greater than zero and fat mass is non-negative and not greater than weight; otherwise no value is produced.
A value reported directly by the scale always takes precedence, and the `bodyFatPercentDerived` / `leanMassDerived`
flags record which case applied. Derived values are labelled in the UI and exported with a distinct Health Connect
client record id (see [HEALTH_CONNECT_EXPORT.md](HEALTH_CONNECT_EXPORT.md)).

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


## Extended WPP metadata retained by the audit build

The parser also retains protocol extensions without assigning them a medical meaning:

| WPP object ID | Object | Parsed fields | Scope |
|---:|---|---|---|
| 299 | StoredMeasureMetaExtend | `algo` | Measurement group |
| 329 | AlgorithmVersion | `type`, `version` | Most recently received StoredMeasureData |
| 330 | FirmwareVersion | `version` | Measurement group |
| 2451 | StoredMeasureDataExtendPos | `position` | Most recently received StoredMeasureData |
| 2489 | AlgoParam | `id`, `value` (multiple entries retained) | Most recently received StoredMeasureData |
| 2530 | MeasureAttribut | unsigned `value` | Measurement group |

The parser retains the raw value bytes of each structurally delimited TLV as hexadecimal data alongside decoded fields. `ParsedMeasurements.rawObjects` is the response-wide index in original wire order and includes known objects, unknown objects, malformed known-extension payloads, and the `T_NULL` terminator. Each entry records its original payload index and the byte offset of the four-byte TLV header within that payload. Per-record `WppMeasurement.rawObjects` remains a separate, conservative view: unknown objects are retained as group/unassociated objects and are not assigned to a measurement value. A malformed extension payload is retained even when its size prevents decoding. The original stored-list payload bytes remain the authoritative lossless source; the parser index does not rewrite them.

This is diagnostic information only: no additional WPP type is mapped to a metric, no meaning is assigned to unknown fields, and no calculation or export behaviour changes as a result. The response-wide `ParsedMeasurements.rawObjects` index, its payload offsets, and the complete original payloads are not persisted in Room. The existing `wppDiagnostics` column continues to store the reduced, formatted per-record audit string produced by the mapper (including the raw HEX values that the current formatter already selects); it is not a substitute for the complete response-wide TLV index. The opt-in encrypted capture is a separate file-based feature and is not part of this parser change.


### Raw-object association rules

The original Withings parser associates `StoredMeasureDataExtendPos`, `AlgoParam` and `AlgorithmVersion` with the most recently received `StoredMeasureData` in the current group. The audit parser follows that ordering only for these known object classes. Their payload sizes and field widths are taken from the generated Withings WPP classes: position 1 byte, AlgoParam 6 bytes (`short id` + `int value`), AlgorithmVersion 8 bytes (`int type` + `int version`), FirmwareVersion 4 bytes, and MeasureAttribut 4 bytes.

Unknown TLV objects are deliberately not assigned to a measurement value. They are retained as group/unassociated HEX payloads. Leading unknown objects received before the first StoredMeasureMeta are carried forward as unassociated objects in the first parsed group. This is diagnostic preservation, not a claim about their protocol meaning.

### Raw TLV location metadata

`Tlv.offset` is the byte offset of the TLV header (type + length), not the start of its value. `WppRawObject.payloadIndex` identifies which stored-list notification payload contained the object. These two fields allow an analyst to locate the raw value in the original payload without guessing how TLVs are associated across payload boundaries. `measurementIndex` is retained for compatibility with the current model and denotes a decoded value index only when that association is established by the existing parser rules; `null` means no such association was established.

The strict TLV framing check is unchanged: a declared TLV length extending beyond the payload still causes parsing to fail as before. In that case the response bytes themselves must be preserved by the capture layer; the parser does not attempt to resynchronise or infer a new TLV boundary. Up to three trailing alignment bytes that do not form a complete four-byte TLV header are likewise not presented as TLV objects.

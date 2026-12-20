# Reference ranges and dual indicators

Withings Bridge shows a reference indicator only where the displayed model is explicitly identified and the required local data is available. A missing range is shown as **no reliable WBS13 reference range**; the app does not invent a norm, infer ethnicity, or turn a result into a diagnosis. The Trends selected-weigh-in panel also shows a separate neutral comparison with strictly earlier measurements from the same local profile.

## Personal-history indicator

- Uses only strictly earlier grouped weigh-ins: the selected weigh-in and all future measurements are excluded.
- Requires at least three prior values for that metric before drawing the bar.
- Displays the minimum, median and maximum numerically. The marker is the selected value.
- Uses a neutral cyan/blue/purple palette and no good/bad or medical category.
- Is unavailable when no local profile is selected or when there are fewer than three prior values.

## Reference indicator

The current reference side is metric-specific and deliberately conservative:

| Metric | Displayed reference | Evidence class | Required local data and limits |
| --- | --- | --- | --- |
| BMI | CDC adult BMI screening categories | Clinical screening | Date of birth; completed age at that historical weigh-in must be 20+. BMI is not sex-specific. No adult category is applied below age 20. |
| Weight | BMI-derived adult weight interval at BMI 18.5 and 25 | Clinical-derived | Date of birth, age 20+ and the height effective at that weigh-in. Explicitly labelled BMI-derived, not ideal weight or a weight-loss target. |
| Body fat | Gallagher 2000 white-subgroup BMI-equivalent research markers at 18.5, 25 and 30 | Research, provisional | Date of birth, biological sex and historical age 20–79. White-subgroup model only; no ethnicity is inferred and there is no ethnicity selector. Not a WBS13-validated normal range. |
| Fat mass | The same Gallagher body-fat markers converted to kilograms with the weight from the same weigh-in | Research, provisional | Same demographic limits as body fat, plus a finite selected weight. This is not an independent fat-mass norm. |
| BMR | Mifflin-St Jeor predicted resting energy expenditure | Predictive research formula | Date of birth, biological sex, adult historical age, historical height and same-weigh-in weight. Shown as predicted REE, not measured BMR; there is no normal/abnormal category. |
| Visceral fat | Withings Visceral Fat Index 0–20; 0–5 normal, 5.1–20 high | Manufacturer-specific | No demographic model. Labelled as a Withings proprietary score, not a clinical body-fat percentage. |

The Gallagher thresholds embedded from the supplied refinement dataset are:

| Sex | Age band | Marker at BMI 18.5 | Marker at BMI 25 | Marker at BMI 30 |
| --- | --- | --- | --- | --- |
| Male | 20–39 | 8% | 21% | 26% |
| Male | 40–59 | 11% | 23% | 29% |
| Male | 60–79 | 13% | 25% | 31% |
| Female | 20–39 | 21% | 33% | 39% |
| Female | 40–59 | 23% | 35% | 41% |
| Female | 60–79 | 25% | 38% | 43% |

These are research-derived body-fat equivalents, not normal ranges validated for the WBS13. The UI uses a provisional research colour rather than the CDC BMI healthy-band green, presents no categorical diagnosis and does not use words such as “obesity” from this comparison. The model is not applied below age 20 or above age 79. Age is completed age on the local calendar date of the individual weigh-in, and height is the value effective on that date; today's age or current height is not substituted when dated history exists.

## Date of birth, sex and height

Date of birth and biological sex are stored locally and are optional at the storage layer. They are required only for the demographic reference calculations above; missing values never block BLE reads, local measurement storage, history or the rest of the app. Existing profiles are preserved and show a clear profile-completion prompt. New profiles can also skip completion and still sync/store measurements, but personalised reference indicators remain withheld with an explicit missing-data status instead of inventing values.

Biological sex has exactly two stored choices, Male and Female (Mężczyzna and Kobieta). The app never infers sex from a name, WPP ID, body weight, device reading, language or country. Height-dependent references reuse the dated height history, including the height effective at each historical weigh-in.

## Metrics without a reference indicator

No reference bar is invented for lean mass, muscle mass, water mass, bone mass, heart rate, vascular age, metabolic age or unlisted metrics. In particular:

- Gallagher body-fat equations are used only for the provisional body-fat/fat-mass research comparison described above; they are not a WBS13 clinical validation.
- FMI and FFMI are not applied because the exact Schutz table scope and the WBS13 field semantics needed for a defensible mapping are not verified. FFMI would also require confirmation that the available lean-mass value represents total fat-free mass. FMI/FFMI are not mapped to skeletal-muscle-index categories.
- EWGSOP2 appendicular lean-mass thresholds are not applied to WBS13 total muscle mass.
- Withings Body+ legacy ranges and BodyScan2/BodyFit BodyProfile SMI/FMI categories are not WBS13-confirmed norms.
- WBS13 BIA is not treated as clinically validated during pregnancy. The app does not ask for pregnancy as a mandatory profile field and does not expose a BIA clinical interpretation that would need a pregnancy-specific model.
- Water and bone values have personal-history comparison only, with no WBS13 clinical range and no osteoporosis diagnosis.
- Standing heart rate has personal-history comparison only; resting-heart-rate cutoffs are not applied.
- Metabolic age is shown descriptively without an invented threshold table. Vascular age is not a WBS13 output and has no reference indicator.
- BMR has the separate predicted-REE context above, not a good/bad band or a clinical range for the device value.

## Health Connect activity context

Activity is optional, read-only context and never a reference range or threshold modifier. Steps use Health Connect aggregation so overlapping writers are de-duplicated; exercise sessions are counted after exact duplicate intervals are removed. The summary can show total steps, average steps per day, active days, exercise-session count and workout minutes for 7, 30 or 90 days. Moderate/vigorous minutes are not shown because the packaged Health Connect client does not provide `ActivityIntensityRecord`.

Activity never changes BMI, Gallagher body-fat/fat-mass markers, FMI/FFMI or VFI thresholds. It is described as observational, not causal, and steps do not measure exercise intensity or strength training. Health Connect is one shared device store, so the user maps exact discovered source and record types to active local profiles; otherwise activity stays unassigned. A profile has at most one steps source, while exercise sources are deduplicated by exact interval. Sources that mix people or cannot be separated by Health Connect metadata require a manual decision and are never inferred from weight, names or step count.

## Sources verified for the displayed models

- CDC adult BMI categories: [Adult BMI Categories](https://www.cdc.gov/bmi/adult-calculator/bmi-categories.html). The page states that categories apply to adults 20 and older and gives underweight <18.5, healthy weight 18.5 to <25, overweight 25 to <30 and obesity 30+.
- CDC BMI formula: [Calculating BMI](https://www.cdc.gov/growth-chart-training/hcp/using-bmi/calculating-bmi.html). BMI = weight (kg) / height (m)^2.
- NICE NG246: [Identifying and assessing overweight, obesity and central adiposity](https://www.nice.org.uk/guidance/ng246/chapter/Identifying-and-assessing-overweight-obesity-and-central-adiposity). Used as context for BMI limitations and the distinction between BMI and central adiposity; it does not create a WBS13 body-composition norm.
- Gallagher et al., body-fat equations: [DOI 10.1093/ajcn/72.3.694](https://doi.org/10.1093/ajcn/72.3.694). Used for the white-subgroup BMI-equivalent research thresholds listed above, not as a WBS13 validation.
- Mifflin-St Jeor resting energy expenditure: [PubMed 2305711](https://pubmed.ncbi.nlm.nih.gov/2305711/). Used only for predicted REE.
- Withings Visceral Fat Index: [Withings support answer](https://support.withings.com/hc/en-us/community/posts/28640653635345-What-does-the-visceral-fat-measurement-actually-mean). The official answer states the Body Smart index is a 0–20 scale with 0–5 normal and cannot be directly compared to percentage-based measurements.
- Withings BIA accuracy limitations: [Withings body-composition accuracy](https://support.withings.com/hc/en-us/articles/14294741981585-Body-Smart-Body-Composition-Accuracy-Issues).
- Health Connect steps: [Android steps guide](https://developer.android.com/health-and-fitness/health-connect/features/steps).
- Health Connect read data and history: [Read data](https://developer.android.com/health-and-fitness/health-connect/read-data).

## Research reviewed but deliberately not exposed as WBS13 norms

- Schutz, Kyle and Pichard, FMI/FFMI reference values: [Nature article](https://www.nature.com/articles/0802037).
- EWGSOP2: [Age and Ageing article](https://academic.oup.com/ageing/article/48/1/16/5126243).
- Withings Body+ legacy body-composition ranges: [Withings support](https://support.withings.com/hc/en-us/articles/218500778-Body-What-are-the-normal-ranges-for-body-composition).
- Withings metric comparison: [Withings support](https://support.withings.com/hc/en-us/articles/48036464765585-Scales-Comparing-Metrics-and-Features).

These sources are recorded so future work does not silently turn a research model into a clinical norm. They are not used to colour every row.


## Screenshot-observed WBS13 composition calibration

A narrowly scoped calibration has been added for the exact profile cell visible in the supplied Withings Body Smart screenshots: male, age 25–40 at the measurement date, height 175 cm. It is not presented as a published or universal Withings algorithm and is not extrapolated to other profiles.

The screenshots show the following percentage intervals:

| Metric | Normal interval |
|---|---:|
| Muscle mass | 59.0–75.7% |
| Lean mass | 62.0–79.5% |
| Body water | 44.0–55.4% |
| Bone mass | 3.0–3.9% |

WPP provides these component masses in kg. For the reference status only, the app calculates component mass / body weight from the same weigh-in × 100. Original stored values are not modified. Missing or invalid same-weigh-in body weight makes the reference unavailable.

Body-fat screenshots show a low boundary of 12% and a very-high boundary of 32%, but do not expose the normal/high transition. The app therefore does not invent a complete manufacturer classification from those partial observations; the existing Gallagher comparison remains explicitly labelled as research context.

The calibration is evidence from one user-visible app profile, not a medical reference interval. It must be expanded only when additional Withings screenshots or primary documentation establish the corresponding demographic and height-dependent thresholds.

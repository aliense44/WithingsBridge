# Reference ranges

Withings Bridge shows reference ranges only where there is a documented basis for the range. A missing range is shown explicitly as **No reference range**; the app does not invent a norm and does not treat the result as a medical diagnosis.

## BMI

The only reference range in version 2.3.0 is adult BMI. It uses the CDC adult BMI categories for people aged 20 or older. The CDC states that these categories are based on BMI regardless of age, sex or race.

| BMI (kg/m²) | Category used by the app |
| --- | --- |
| less than 18.5 | Low |
| 18.5 to less than 25 | Normal |
| 25 to less than 30 | Above range |
| 30 or greater | High |

Source: [CDC, Adult BMI Categories](https://www.cdc.gov/bmi/adult-calculator/bmi-categories.html), reviewed by the CDC on 19 March 2024.

The visual is a screening aid. BMI is calculated from the profile weight and the profile height valid at that measurement time; it is not a diagnosis. A later height change does not rewrite earlier BMI values.

## Other parameters

Version 2.3.0 does not show invented reference ranges for body fat, fat mass, lean mass, muscle mass, water mass, bone mass, visceral fat, BMR, heart rate, vascular age or metabolic age. Credible ranges for these parameters depend on evidence and on user characteristics such as age, sex, measurement method or device, and this release has no sufficiently sourced, device-specific basis for them.

The app therefore shows the measured value and, where applicable, the existing calculated/scale source label, but no reference-range marker for those parameters. This is deliberate.

## BIA and hydration

Body-composition values reported by the scale use bioelectrical impedance analysis (BIA). Hydration, recent exercise, food and measurement conditions can affect the result. The app labels BIA limitations in measurement details and does not present those values as a diagnosis.

## Profile data

Optional sex and birth date were considered for future ranges, but were not added in 2.3.0. The only implemented range is the CDC adult BMI category, which does not require sex or birth date. Adding personal fields without a working, sourced range would collect sensitive data without a user benefit. No Room schema change was made for reference ranges.

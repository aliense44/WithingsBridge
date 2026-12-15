# Reference ranges and dual indicators

Withings Bridge shows a reference indicator only where the evidence supports the displayed model. A missing range is shown explicitly as **no reliable WBS13 reference range**; the app does not invent a norm, infer ethnicity, or treat a result as a diagnosis. The Trends selected-weigh-in panel also shows a separate neutral comparison with strictly earlier measurements from the same local profile.

## Personal-history indicator

- Uses only strictly earlier grouped weigh-ins: the selected weigh-in and all future measurements are excluded.
- Requires at least three prior values for that metric before drawing the bar. This keeps a min/median/max comparison from being based on one or two points.
- Displays the minimum, median and maximum numerically. The marker is the selected value.
- Uses a neutral cyan/blue/purple palette and no good/bad or medical category.
- Is unavailable when no local profile is selected or when there are fewer than three prior values.

## Reference indicator

The reference side is deliberately conservative in 2.3.1:

| Metric | Displayed reference | Evidence class | Notes |
| --- | --- | --- | --- |
| BMI | CDC adult BMI categories for people aged 20 or older | Clinical screening | Requires a local date of birth and completed age at that historical weigh-in. No adult category is applied below age 20. |
| Weight | BMI-derived adult weight interval | Clinical-derived | Requires a historical height and age 20+. The interval is explicitly labelled BMI-derived, not ideal weight or a weight-loss target. |
| Visceral fat | Withings Visceral Fat Index 0–20; 0–5 normal, 5.1–20 high | Manufacturer-specific | Labelled as a Withings proprietary score, not a clinical body-fat percentage. Does not require a demographic model. |

No reference bar is shown for body fat, fat mass, lean mass, muscle mass, water mass, bone mass, BMR, heart rate, vascular age or metabolic age. In particular:

- WBS13 BIA body composition is not treated as clinically validated during pregnancy. The app does not ask for pregnancy as a mandatory profile field, and it does not expose a BIA clinical interpretation that would need a pregnancy-specific model.
- Gallagher body-fat equations, FMI/FFMI population percentiles and EWGSOP2 appendicular lean-mass thresholds were reviewed as research input but are not presented as WBS13 reference ranges in this release. The supplied research does not establish the required WBS13 field semantics and validation for all of them.
- Withings Body+ legacy ranges are not treated as WBS13-confirmed.
- Vascular age is not exposed as a WBS13 output or given an invented range.
- BMR is not given a good/bad band. Mifflin-St Jeor remains a predicted REE research formula, not a clinical range for the device value.
- Metabolic age is not given a threshold table.

## Sources verified for the displayed models

- CDC adult BMI categories: [Adult BMI Categories](https://www.cdc.gov/bmi/adult-calculator/bmi-categories.html). The page states that categories apply to adults 20 and older and gives underweight <18.5, healthy weight 18.5 to <25, overweight 25 to <30 and obesity 30+.
- CDC BMI formula: [Calculating BMI](https://www.cdc.gov/growth-chart-training/hcp/using-bmi/calculating-bmi.html). BMI = weight (kg) / height (m)^2.
- NICE NG246, identifying and assessing overweight and obesity: [NICE NG246](https://www.nice.org.uk/guidance/ng246/chapter/Identifying-and-assessing-overweight-obesity-and-central-adiposity). Used as context for BMI limitations and the distinction between BMI and central adiposity; it does not create a WBS13 body-composition range.
- Withings Visceral Fat Index: [Withings support answer](https://support.withings.com/hc/en-us/community/posts/28640653635345-What-does-the-visceral-fat-measurement-actually-mean). The official answer states the Body Smart index is a 0–20 scale with 0–5 normal and that it cannot be directly compared to percentage-based measurements.

## Research reviewed but not exposed as WBS13 norms

- Gallagher et al., body-fat equations: [DOI 10.1093/ajcn/72.3.694](https://doi.org/10.1093/ajcn/72.3.694).
- Schutz, Kyle and Pichard, FMI/FFMI reference values: [Nature article](https://www.nature.com/articles/0802037).
- Mifflin-St Jeor resting energy expenditure: [PubMed 2305711](https://pubmed.ncbi.nlm.nih.gov/2305711/).
- EWGSOP2: [Age and Ageing article](https://academic.oup.com/ageing/article/48/1/16/5126243).
- Withings Body+ legacy body-composition ranges: [Withings support](https://support.withings.com/hc/en-us/articles/218500778-Body-What-are-the-normal-ranges-for-body-composition).
- Withings metric comparison: [Withings support](https://support.withings.com/hc/en-us/articles/48036464765585-Scales-Comparing-Metrics-and-Features).

These sources are recorded so future work does not silently turn a research model into a clinical norm. They are not used to colour every row.

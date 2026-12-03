# FEVER sample evidence preparation

The existing 20-record sample supplies the admin panel's offline evaluation.
It uses the current Java `FactChecker`; it does not train a model or change
the verification algorithm.

## Run in the application

Restart the application, sign in as an Admin, open **Manage Datasets**, and click
**Run Evaluation**. This runs the 14 ready cases, shows expected versus predicted
labels and saved references, and lists the six excluded cases separately. No
Gemini or Wikipedia requests are made. The rest of the app still uses PostgreSQL
for accounts and login.

Keep this folder alongside `backend`. The application resolves it when started
from `backend` or the project root. For a different layout, set the Spring property
`app.fever-data-directory` to the folder containing these files. Missing, corrupt,
or changed files disable evaluation until validation succeeds. The latest report
is held in the current login session; it is not persisted in PostgreSQL.

## Files

- `fever_sample_20.jsonl`: original sample, unchanged.
- `fever_sample_20_evidence.jsonl`: all 20 original claims/labels, with manually
  curated reference summaries, short source quotes, and review decisions.
- `fever_sample_20_evidence.manifest.json`: provenance, checksums, and counts.
- `validate_evidence.ps1`: offline validation of record preservation and metadata.

## What is ready

There are **14 ready records: 7 SUPPORTS and 7 REFUTES**. Each has a project-authored
summary grounded in a short Wikipedia quotation and a permanent revision URL.
The quotes were checked against retrieved source text during collection. Summaries
resolve names/pronouns into standalone sentences; they are not verbatim article
extracts. Review notes record interpretive limits, including nationality wording
and the scope of a musician's solo debut.

For Soul Food, a May 2017 revision explicitly says the film was released by Fox
2000 Pictures. That historical revision is used because today's wording separates
the production company from the distributor. The source is identified explicitly;
it is not presented as a passage from today's article.

The original FEVER evidence annotations are retained as `original_fever_evidence`.
The new summaries are manually selected references, not a reconstruction of the
original dump's sentence IDs or a download of the complete FEVER Wikipedia corpus.

## Six original NOT ENOUGH INFO records

These are retained, with relevant context, but are **not eligible for scoring by
default**. FEVER provides no annotated evidence sentence for them. A lack of
annotated evidence must not become an automatic correct prediction by giving the
checker an empty list.

| FEVER ID | Claim topic | Review issue |
| --- | --- | --- |
| 91198 | Colin Kaepernick | Context does not establish the exact season-count detail. |
| 194462 | Tilda Swinton | Biographical context does not establish a dietary claim. |
| 194372 | Happiness in Slavery | The band's genre alone does not establish the song's genre. |
| 166626 | Anne Rice | Retrieved birthplace evidence conflicts with the original NEI label. |
| 140846 | Shooter | The original record does not identify which work the title means. |
| 110177 | House | Assuming the TV series introduces an entity/label ambiguity. |

The original labels have not been corrected or replaced. They are used only to
grade predictions after the checker runs, never as verification evidence.
Review eligibility was decided from source suitability, without using checker
predictions. Resolving these cases requires a documented evidence-selection and
label-review policy. Do not silently drop them from reported dataset totals.

## Evaluation contract

1. Load all 20 rows and show their review status.
2. Pass only a claim and eligible reference `text` to the checker. Expected labels
   and `review_note` are grading metadata, never verification evidence.
3. Compare predicted labels to original labels after checking.
4. Report 20 imported, 14 eligible, and 6 excluded pending review. Calculate the
   diagnostic's accuracy using only eligible rows; show exclusions and class counts.
5. Report actual outcomes, including wrong and unresolved predictions. No checker
   results should be assigned from expected labels or review notes.

This first diagnostic measures classification against manually aligned evidence.
It does **not** evaluate retrieval, establish CS-domain accuracy, or produce an
official FEVER score. The 14 eligible rows do not evaluate expected-NEI performance.
They may still receive an unresolved prediction, which would be an incorrect
prediction for those rows. No performance claim should be made before evaluation.

FEVER uses a June 2017 Wikipedia dump; our references use individually identified
public revisions, mainly current at collection. Describe this as a **FEVER-derived
sample with manually curated Wikipedia evidence**, not an official benchmark run.

## Validate locally

From the project root, with PowerShell:

```powershell
& .\database\FEVER\validate_evidence.ps1
```

No network, Gemini key, Java application, or database is needed for validation.
This checks structure, original record preservation, source metadata, and file
checksums. It cannot independently recheck source quotations without retrieving
the pinned articles again, and it does not judge the claims.

Checksums normalize Windows CRLF line endings to Unix LF before hashing. This
allows GitHub ZIP downloads and Windows checkouts to validate the same content.
Every other byte remains checked; the original claims, labels, and references
are not changed. The manifest identifies this rule as `CRLF-to-LF`.

## Attribution

- Original claim IDs, labels, and annotations: [FEVER dataset](https://fever.ai/dataset/fever.html).
- [FEVER annotation license](https://fever.ai/download/fever/license.html).
- Short Wikipedia quotes are attributed to Wikipedia contributors, with the page
  and revision history linked in each record. Retain those links and applicable
  [Wikipedia reuse terms](https://en.wikipedia.org/wiki/Wikipedia:Copyrights).
- Reference summaries and review notes were prepared for this project on
  December 2, 2026.

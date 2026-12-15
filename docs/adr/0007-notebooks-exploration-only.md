# 0007. Python notebooks only for exploration and analysis

- Status: Accepted
- Date: 2026-12-15

## Context

Choosing chunk sizes, calibrating the distance threshold, comparing prompts and visualizing embeddings are measurement tasks. Python's data and NLP tooling (pandas, matplotlib, UMAP, scikit-learn) is much better suited to them than Java, but ADR 0001 keeps Python out of the runtime.

## Decision

Jupyter notebooks in Python live in `notebooks/`, with dependencies in `notebooks/requirements.txt`. They read the same `datasets/` files and, when needed, the same Postgres database. They are never imported or called by the application. Their conclusions are carried into the product as configuration parameters, ADRs or charts in the README.

## Consequences

- Experiments use the best tools without adding a runtime dependency.
- Results that matter are visible outside the notebooks, so the product does not depend on reading them.
- Drafts are stripped with `nbstripout` before commit; only final notebooks keep their outputs.

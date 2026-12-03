# FP.1 — Product identity implementation checkpoint

Baseline: 5f17781; FP.0 documentation checkpoint: a97e881.

## Scope and source
StorefrontApp uses a pure productAiPrompt helper: Card includes canonical SKU, full name, sizes, colors and stock. ProductDetailModal forwards the exact selected declared variant; a synthetic fallback cannot enter the AI prompt. UUID, variant SKU and checkout legacy product.code are retained. No UI/CSS, authentication, queue, WebSocket or dialogue-memory changes.

Backend translates legacy identifiers only through a parameterized active-products query of source.product.product_id. A missing or non-unique mapping clarifies; digits are never used to manufacture a canonical SKU. Original inference and safety prechecks are preserved. Name/SKU conflict resolution remains in ProductLookupService.

## Evidence at checkpoint
SOURCE_CONFIRMED: all 30 canonical/legacy mappings frozen from PostgreSQL before business tuning (test resource fp12-oracle.json). Frontend regression reproduced 62/62 failing cases before the fix; after fix 62/62 TEST_PASS. Backend identity + existing semantic tests: 38/38 TEST_PASS. Frontend typecheck and production build: TEST_PASS.

NOT_ACCEPTED_YET: G-ASK-30 and selected-variant runtime gates depend on FP.2 inventory. No HTTP or browser acceptance is inferred from these tests. FP.2 report will record the final joint verdict.

No database writes, seeds, migrations, model retraining, push, merge or stable tag.

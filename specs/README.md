# `mfsecuritymetrics` Living Specifications

This directory is the behavioral source of truth for `mfsecuritymetrics`. Update the relevant spec and tests in the same commit whenever validation, merge, or calculation rules change.

## Spec Index & Verification Matrix

| Spec | Scope | Existing Tests | Test Status / Gaps |
| :--- | :--- | :--- | :--- |
| [security-metrics-validation.md](./security-metrics-validation.md) | Imported vs. manual `SecurityMetrics` validation, date gating, currency-change reset, field preservation, and currency conversion | `SecurityMetricsServiceTest` (currency conversion + avg FCF + intrinsic value + import validation tests) | Covered for validation/import rules & core FCF/intrinsic value; lifecycle & opportunity score tests still pending |

## Spec Conventions (Tool-Agnostic Markdown)
- Plain Markdown in Git — compatible with Antigravity, OpenSpec, GitHub Spec Kit, Zed, OpenCode, or any other agent tool.

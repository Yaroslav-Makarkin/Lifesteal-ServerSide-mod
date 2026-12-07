

\# LifeSteal — Blockers and Technical Issues



\*\*Purpose:\*\* Track unresolved technical blockers, reproducible failures, and investigations that prevent implementation or verification.



This document must contain evidence-based information only.



Do not add speculative problems as confirmed blockers.



\---



\## 1. Rules



Every blocker must:



\- Be connected to a specific feature or requirement.

\- Include reproducible evidence whenever possible.

\- Identify what has already been investigated.

\- Explain what prevents progress.

\- Define the next useful investigation or action.

\- Be updated when new evidence becomes available.



Do not use this document as a general task list.



Do not duplicate ordinary implementation bugs that can be fixed directly.



\## 2. Status Definitions



| Status | Meaning |

|---|---|

| `OPEN` | Confirmed issue requiring investigation |

| `IN PROGRESS` | Investigation or resolution is underway |

| `WAITING FOR USER` | A user decision or missing information is required |

| `RESOLVED` | The blocker has been resolved and verified |

| `WONT FIX` | Explicitly accepted as unresolved by the user |



\## 3. Severity



| Severity | Meaning |

|---|---|

| `CRITICAL` | Prevents server startup, risks data loss, or breaks core functionality |

| `HIGH` | Prevents an important feature from working correctly |

| `MEDIUM` | Limits a feature or prevents complete verification |

| `LOW` | Minor issue without major functional impact |



\## 4. Current Blockers



No confirmed blockers have been recorded in this document.



This does not mean that the project has no unresolved issues. It means that no current blocker has been documented here with sufficient evidence.



\## 5. Blocker Entry Template



Use this template for every new blocker:



\### B-XXX — Short descriptive title



\- \*\*Status:\*\* OPEN

\- \*\*Severity:\*\* MEDIUM

\- \*\*Affected requirements:\*\* R-XX

\- \*\*Affected files:\*\* `path/to/file`

\- \*\*First observed:\*\* YYYY-MM-DD



\#### Description



Describe the exact problem.



\#### Expected behavior



Describe what should happen according to `REQUIREMENTS.md`.



\#### Actual behavior



Describe what actually happens.



\#### Reproduction



Provide the exact steps or command needed to reproduce the issue.



\#### Evidence



Include relevant:



\- Error messages.

\- Stack traces.

\- Test output.

\- Source locations.

\- API documentation.

\- Runtime observations.



\#### Investigation



List what has already been checked and what the results were.



\#### Next action



Describe the smallest useful next step.



\#### Resolution



Leave empty until the issue has been resolved and verified.



\---



\## 6. Resolution Rules



When a blocker is resolved:



1\. Verify the correction.

2\. Confirm that the original failure no longer occurs.

3\. Run relevant regression checks.

4\. Update the blocker status to `RESOLVED`.

5\. Record the resolution and supporting evidence.

6\. Update related documentation if necessary.



Do not delete resolved entries immediately.



Keep them as historical evidence when they may prevent repeated investigation.



\## 7. Relationship to Other Documents



\- `AGENTS.md` defines safety and development rules.

\- `REQUIREMENTS.md` defines expected behavior.

\- `API-NOTES.md` records verified API findings.

\- `RALPH-VERIFY.md` defines verification procedures.

\- `BLOCKED.md` records issues that prevent progress.



A blocker must not silently change a functional requirement.



If resolving a blocker requires changing expected gameplay behavior, obtain the user's approval first.



\---



\## 8. Final Rule



A blocker is a documented obstacle supported by evidence, not an excuse to stop investigating or a guess about why something might fail.




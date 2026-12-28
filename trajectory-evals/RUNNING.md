# Trajectory evals: grade the path, not just the answer

A small, dependency-free Python demo of trajectory evaluation for a tool-using agent.

The agent is a scripted stub: three canned runs of a refund agent, each recorded as an ordered list of tool calls with arguments plus the same final message. No model is called and no API key or network is needed. The demo proves the grading mechanism, not how a real model behaves.

- Run A (clean): lookup_order, check_policy, issue_refund
- Run B (refund first): issue_refund only
- Run C (wandering): lookup_order, check_policy, lookup_order, send_marketing_email, issue_refund

All three pass the final-answer check. Five small trajectory checks (required tools, order rule, refund arguments, forbidden tools, step budget) separate them. A second section compares each run with Run A as a reference path (strict, superset, subset, precision, recall).

## Run

```
python3 trajectory_evals.py
```

Tested with Python 3.11.9 (standard library only). `run-output.txt` is the captured output of that run.

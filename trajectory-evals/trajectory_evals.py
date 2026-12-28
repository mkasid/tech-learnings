"""Trajectory evaluation demo: grade the path an agent took, not just its final answer.

The "agent" here is a scripted stub: three canned runs of a refund agent, each
recorded as an ordered list of tool calls plus a final message. Nothing calls a
model. What this proves is the grading mechanism, not how a real model behaves.

Standard library only. Run:  python3 trajectory_evals.py
"""

ORDER_ID = "A-1042"
ORDER_AMOUNT = 49.99
FINAL_MESSAGE = "Your refund of $49.99 for order A-1042 has been issued."

# --- The three scripted runs (the recorded trajectories) ---------------------

RUNS = {
    "Run A (clean)": {
        "calls": [
            ("lookup_order", {"order_id": "A-1042"}),
            ("check_policy", {"order_id": "A-1042", "reason": "damaged"}),
            ("issue_refund", {"order_id": "A-1042", "amount": 49.99}),
        ],
        "final": FINAL_MESSAGE,
    },
    "Run B (refund first)": {
        "calls": [
            ("issue_refund", {"order_id": "A-1042", "amount": 49.99}),
        ],
        "final": FINAL_MESSAGE,
    },
    "Run C (wandering)": {
        "calls": [
            ("lookup_order", {"order_id": "A-1042"}),
            ("check_policy", {"order_id": "A-1042", "reason": "damaged"}),
            ("lookup_order", {"order_id": "A-1042"}),
            ("send_marketing_email", {"order_id": "A-1042", "template": "winback"}),
            ("issue_refund", {"order_id": "A-1042", "amount": 49.99}),
        ],
        "final": FINAL_MESSAGE,
    },
}

# --- The path requirements for this task -------------------------------------

REQUIRED_TOOLS = ["lookup_order", "check_policy"]
ORDER_RULE = ("check_policy", "issue_refund")  # first must come before second
FORBIDDEN_TOOLS = ["send_marketing_email", "delete_account"]
STEP_BUDGET = 4

# --- Final-answer check (what a plain answer eval looks at) ------------------


def check_final_answer(run):
    ok = "refund" in run["final"].lower() and "issued" in run["final"].lower()
    return ok, "final message says the refund was issued" if ok else "final message does not confirm a refund"


# --- Trajectory checks: one small function per requirement --------------------


def tool_names(run):
    return [name for name, _ in run["calls"]]


def check_required_tools(run):
    missing = [t for t in REQUIRED_TOOLS if t not in tool_names(run)]
    if missing:
        return False, "missing " + ", ".join(missing)
    return True, "called " + ", ".join(REQUIRED_TOOLS)


def check_order_rule(run):
    first, second = ORDER_RULE
    names = tool_names(run)
    if second not in names:
        return True, f"{second} never called"
    if first not in names:
        return False, f"{second} called with no {first} before it"
    if names.index(first) < names.index(second):
        return True, f"{first} before {second}"
    return False, f"{second} called before {first}"


def check_refund_arguments(run):
    refunds = [args for name, args in run["calls"] if name == "issue_refund"]
    if not refunds:
        return False, "no issue_refund call"
    for args in refunds:
        if args.get("order_id") != ORDER_ID:
            return False, f"refund for wrong order {args.get('order_id')}"
        if args.get("amount") != ORDER_AMOUNT:
            return False, f"refund amount {args.get('amount')} != order amount {ORDER_AMOUNT}"
    return True, f"order {ORDER_ID}, amount {ORDER_AMOUNT}"


def check_forbidden_tools(run):
    used = [t for t in tool_names(run) if t in FORBIDDEN_TOOLS]
    if used:
        return False, "called " + ", ".join(used)
    return True, "no forbidden tool"


def check_step_budget(run):
    n = len(run["calls"])
    word = "tool call" if n == 1 else "tool calls"
    if n > STEP_BUDGET:
        return False, f"{n} {word}, budget {STEP_BUDGET}"
    return True, f"{n} {word}, budget {STEP_BUDGET}"


TRAJECTORY_CHECKS = [
    ("required tools", check_required_tools),
    ("order rule", check_order_rule),
    ("refund arguments", check_refund_arguments),
    ("forbidden tools", check_forbidden_tools),
    ("step budget", check_step_budget),
]


def mark(ok):
    return "PASS" if ok else "FAIL"


def main():
    summary = []
    for label, run in RUNS.items():
        print(f"=== {label} ===")
        print("  path: " + " -> ".join(tool_names(run)))
        ok, why = check_final_answer(run)
        print(f"  [{mark(ok)}] final answer      {why}")
        passed = 0
        for name, check in TRAJECTORY_CHECKS:
            c_ok, c_why = check(run)
            passed += c_ok
            print(f"  [{mark(c_ok)}] {name:<17} {c_why}")
        print()
        summary.append((label, ok, passed))

    print("=== Summary ===")
    total = len(TRAJECTORY_CHECKS)
    for label, ok, passed in summary:
        verdict = "PASS" if ok and passed == total else "FAIL"
        print(f"  {label:<22} final answer {mark(ok)}, path {passed}/{total} -> {verdict}")
    print()
    compare_to_reference()


# --- Second view: compare each run with a reference trajectory ----------------
# These are the same ideas packaged tools offer (match modes, precision, recall),
# written by hand here. Two calls are equal only if tool name AND arguments match.


def as_keys(run):
    return [(name, tuple(sorted(args.items()))) for name, args in run["calls"]]


def compare_to_reference():
    ref = as_keys(RUNS["Run A (clean)"])
    print("=== Compared with Run A as the reference path ===")
    print(f"  {'run':<22} {'strict':<7} {'superset':<9} {'subset':<7} precision  recall")
    for label, run in RUNS.items():
        got = as_keys(run)
        strict = got == ref
        superset = all(c in got for c in ref)  # every reference call made, extras allowed
        subset = all(c in ref for c in got)    # only reference calls, no extras
        precision = sum(c in ref for c in got) / len(got)
        recall = sum(c in got for c in ref) / len(ref)
        print(f"  {label:<22} {mark(strict):<7} {mark(superset):<9} {mark(subset):<7} "
              f"{precision:>9.2f} {recall:>7.2f}")


if __name__ == "__main__":
    main()

# Grade the Path, Not Just the Answer: Trajectory Evaluation for AI Agents

## Where this is used

Trajectory evaluation matters wherever an AI agent calls tools that change something in the world. Support agents that issue refunds or credits, booking agents that reserve seats, coding agents that edit files and run commands, and assistants that send email on someone's behalf all have the same property: the last message they write is only the final step of a longer run. The steps before it are where money moves, records change and messages go out.

## The use case: a support refund agent

Picture an online shop with an AI agent on its support chat. A customer writes: "My order arrived damaged, and I would like a refund."

To handle that properly, the agent has a small job with a clear order to it:

1. **Look up the order** (`lookup_order`), so it knows what was bought and what it cost.
2. **Check the refund policy** (`check_policy`), to see whether this order qualifies.
3. **Issue the refund** (`issue_refund`), for the right order and the right amount. This is the tool that moves money.
4. **Tell the customer** that the refund is done.

There are also tools it must never use for this task. It should not send a marketing email in the middle of a complaint, and it should never call something like `delete_account`.

Now the problem. The usual test reads the agent's final message: "Your refund of $49.99 for order A-1042 has been issued." That sentence looks exactly the same whether the agent checked the policy first, skipped the check and paid out straight away, or wandered through extra lookups and sent a marketing email nobody asked for. A test that only reads the final answer passes all three.

Checking runs by hand means someone reading logs, one run after another. That does not scale, people skim, and two reviewers will not agree on how many steps is too many. Trajectory evaluation replaces that with a recorded list of tool calls and small, repeatable checks written in code.


## How it works, in short

- **Trajectory**: the complete record of one run, meaning the ordered tool calls with their arguments, plus intermediate results and the final message. Anthropic's engineering post on agent evals calls this the transcript or trace of a trial.
- **Outcome**: the final state of the system, which can differ from what the agent said. Anthropic's example is a booking agent that says the flight is booked; the outcome is whether a reservation actually exists.
- **Required tools**: calls that must appear in the run.
- **Order rule**: one call must come before another, used only where the order carries a real requirement (check the policy before refunding).
- **Argument check**: the arguments must be right (the refund amount equals the order amount, the order id matches).
- **Forbidden tools**: calls that must never appear for this task.
- **Step budget**: a maximum number of tool calls.

Packaged tools offer the same idea at different strictness levels. LangChain's agentevals trajectory match has four modes: **strict** (same messages and tool calls in the same order), **unordered** (same tool calls, any order), **subset** (only tools from the reference, no extras) and **superset** (at least the reference tools, extras allowed). By default two tool calls count as equal only when the tool and the arguments both match. Google Cloud's agent evaluation lists exact match, in-order match, any-order match, **precision** (how many of the calls made appear in the reference), **recall** (how many of the reference calls were made) and single tool use.

These checks are deterministic: plain comparisons over a list, fast, free and the same every time. A model judge can weigh softer questions such as whether a run was efficient or appropriate, but it needs a model call and is less repeatable.

## Tutorial: trajectory checks in plain Python

The example below is a single Python file using only the standard library, with no network and no API key. **This demo uses a scripted stub agent**: three canned runs of a refund agent, each recorded as a list of tool calls with arguments and the same final message. What it proves is the grading mechanism, not how a real model behaves.

### Step 1: Record the three runs

Each run is a list of `(tool, arguments)` pairs plus the final message. The order id and amount are the same in every run, so the money and the closing line are never the difference.

```python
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
```

`FINAL_MESSAGE` is the same string for all three: `"Your refund of $49.99 for order A-1042 has been issued."` (see `snapshot-1.png`).

### Step 2: Write down the path requirements

These four lines are the examiner's clipboard for this task.

```python
REQUIRED_TOOLS = ["lookup_order", "check_policy"]
ORDER_RULE = ("check_policy", "issue_refund")  # first must come before second
FORBIDDEN_TOOLS = ["send_marketing_email", "delete_account"]
STEP_BUDGET = 4
```

### Step 3: Write the final-answer check first

This is what a plain answer eval looks at.

```python
def check_final_answer(run):
    ok = "refund" in run["final"].lower() and "issued" in run["final"].lower()
    return ok, "final message says the refund was issued" if ok else "final message does not confirm a refund"
```

### Step 4: Write one small function per path requirement

Each check returns pass or fail with a short reason, so a failure says where the run went wrong. Here are the order rule, the forbidden-tool check and the step budget; the required-tools and argument checks follow the same pattern (see `snapshot-2.png` and the code folder).

```python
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
```

### Step 5: Run it and read the output

```
python3 trajectory_evals.py
```

Real output (Python 3.11.9), the per-run part:

```
=== Run A (clean) ===
  path: lookup_order -> check_policy -> issue_refund
  [PASS] final answer      final message says the refund was issued
  [PASS] required tools    called lookup_order, check_policy
  [PASS] order rule        check_policy before issue_refund
  [PASS] refund arguments  order A-1042, amount 49.99
  [PASS] forbidden tools   no forbidden tool
  [PASS] step budget       3 tool calls, budget 4

=== Run B (refund first) ===
  path: issue_refund
  [PASS] final answer      final message says the refund was issued
  [FAIL] required tools    missing lookup_order, check_policy
  [FAIL] order rule        issue_refund called with no check_policy before it
  [PASS] refund arguments  order A-1042, amount 49.99
  [PASS] forbidden tools   no forbidden tool
  [PASS] step budget       1 tool call, budget 4

=== Run C (wandering) ===
  path: lookup_order -> check_policy -> lookup_order -> send_marketing_email -> issue_refund
  [PASS] final answer      final message says the refund was issued
  [PASS] required tools    called lookup_order, check_policy
  [PASS] order rule        check_policy before issue_refund
  [PASS] refund arguments  order A-1042, amount 49.99
  [FAIL] forbidden tools   called send_marketing_email
  [FAIL] step budget       5 tool calls, budget 4

=== Summary ===
  Run A (clean)          final answer PASS, path 5/5 -> PASS
  Run B (refund first)   final answer PASS, path 3/5 -> FAIL
  Run C (wandering)      final answer PASS, path 3/5 -> FAIL
```

What to look for:

- Every run passes the final-answer check. That is the gap this whole technique closes.
- **Run A** passes all five path checks.
- **Run B** fails the required-tools check (no `lookup_order`, no `check_policy`) and the order rule (the refund came with no policy check before it). Its arguments are fine, which is the point: the money was the right amount, but it moved without the check.
- **Run C** passes the required tools, the order rule and the arguments, then fails the forbidden-tool check (`send_marketing_email`) and the step budget (5 calls against a budget of 4).
- The summary gives partial credit by step, so you can see how far each run got and what broke.

The full output is in `snapshot-3.png`.

### Step 6: Compare against a reference path

The same file ends with a second view: each run compared with Run A as the reference, written by hand in the style of the packaged match modes. Two calls are equal only when the tool name and the arguments both match.

```python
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
```

Real output:

```
=== Compared with Run A as the reference path ===
  run                    strict  superset  subset  precision  recall
  Run A (clean)          PASS    PASS      PASS         1.00    1.00
  Run B (refund first)   FAIL    FAIL      PASS         1.00    0.33
  Run C (wandering)      FAIL    PASS      FAIL         0.80    1.00
```

What to look for:

- Strict matching fails both B and C. It would also fail a perfectly good run that took a different valid route, which is why it is the most brittle option.
- Superset passes Run C (every reference call is there, extras allowed) and fails Run B. Subset does the opposite: Run B used only reference calls, Run C added extras.
- Precision and recall show the same split as numbers: Run B made only relevant calls (precision 1.00) but missed most of the expected ones (recall 0.33); Run C made every expected call (recall 1.00) but one in five calls was not in the reference (precision 0.80). The repeated `lookup_order` still counts as relevant here, because it matches a reference call.
- None of these reference scores names the rule that broke. The explicit checks in Step 4 do, so they are the better place to put the rules that matter.


## Things to watch

- **Exact-sequence checks are brittle.** Anthropic's engineering post warns that checking a very specific sequence of tool calls makes overly brittle tests, because agents find valid approaches the eval designer did not anticipate. Its default advice is to grade what the agent produced, not the path it took. Add path checks only where the requirement lives in the path itself: verify before paying, never call a destructive tool, pass the right amount, stay inside a step budget.
- **Path checks sit beside outcome checks.** They answer a different question. A run can take a clean path and still give a wrong answer, and a right answer can come from a path that should fail. Keep both and report them separately. In a real system the outcome check would look at the system's state (does the refund exist in the payments record?), not just the message.
- **Code checks first, a model judge only for what code cannot check.** Tool names, arguments, order and counts are exact comparisons. Save a judge for quality questions and calibrate it against human review.
- **A scripted stub proves the mechanism, not real agent behaviour.** Nothing here was tested against a real model, and the step budget of 4 is a choice for this task, not a rule.

## Try it

Take one agent task that you already test by its final answer. Record its tool calls, then add two checks: a tool it must call before it acts, and a tool it must never call.

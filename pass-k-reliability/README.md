# Once Is Not Every Time: pass@k versus pass^k for AI agents

An agent that gets a task right once has shown that it can do the task. It has not shown that it will do it right the next time. Language models sample their output, so the same input can produce a different reply on the next call. A single test run per task mixes skill and luck into one number.

Two measures pull those apart. **pass@k** asks whether at least one of k attempts succeeds. **pass^k** (read "pass hat k") asks whether all k attempts succeed. This tutorial explains both, then builds a small repeated-trial eval in plain Python against a real Gemini model.

## Where this is used

- Support agents that make decisions customers see directly, such as refunds, cancellations or account changes.
- Billing and back-office helpers that change records.
- Operations triage, where an agent routes or closes tickets.
- Code generation, where several candidates are produced and tests pick one.

## The use case: every run counts, or one good try is enough

Take a store's support agent that decides refunds by following a written policy. Each conversation is a fresh attempt, and nobody reviews the decision before the customer sees it. If one reply in four is wrong, one customer in four gets the wrong decision. The question is not "can it decide a refund correctly?" but "will it decide correctly every time?"

Now take a tool that writes code. It can generate several candidates, and automatic tests keep the one that passes. Here one good attempt out of a few is enough, because something reliable picks it.

The same model can sit behind both. What changes is the question the eval must answer.

Prefer to watch first? The same idea is explained in plain words in a short video: https://go.kasidwala.com/pass-k-reliability-video

## How it works, in short

Run each task n times and count c successes. For a given k:

- **pass@k** is the chance that at least one of k independent trials succeeds. It measures capability under retries or selection. It comes from code generation: the Codex paper (Chen et al., OpenAI, 2021, arXiv 2107.03374) used it on HumanEval, where unit tests pick a correct program. Codex 12B solved 28.8% of problems with a single sample; that 2021 number illustrates the metric, not a current ranking.
- **pass^k** is the chance that all k independent trials succeed, averaged across tasks. It measures reliability. It was proposed in tau-bench (Yao, Shinn, Razavi and Narasimhan, Sierra, arXiv 2406.12045, June 2024), where an agent talks to a simulated user, calls tools and must follow a written policy. There, gpt-4o scored a pass^1 of 61.2% on the retail domain, and its retail pass^8 fell below 25%. In that setup the simulated user ran at temperature 1.0, so part of the variance came from the conversation, not only the agent.

At k = 1 the two measures are the same number. As k grows, pass@k rises toward 100% and pass^k falls toward 0. As illustration arithmetic, a task with a fixed 75% success rate and independent trials gives pass@3 = 1 - 0.25^3, about 98.4%, and pass^3 = 0.75^3, about 42.2%.

From real counts, use the standard estimators from both papers, per task, then average across tasks (C is the binomial coefficient, and n must be at least k):

```
pass@k = 1 - C(n - c, k) / C(n, k)
pass^k = C(c, k) / C(n, k)
```

Plugging the observed rate c/n into p^k instead is biased for finite n.

## Tutorial

The example is plain Python 3 with no framework and no packages to install. **It calls a real Google Gemini model, `gemini-3.5-flash-lite`, on the free tier, at temperature 0.7.** No stub or scripted model is involved. It needs a Gemini API key in the `GEMINI_API_KEY` environment variable.

### Step 1: write tasks a program can grade

Each task has a short prompt, one expected value and a kind that says how to compare. Every prompt ends with the same rule: finish with one line `ANSWER: <value>`. One of the six tasks:

```python
    {
        "id": "invoice",
        "prompt": (
            "Invoice: 37 units at $12.40 each.\n"
            "Tiered discount, applied per unit band (not to the whole order): "
            "units 1-10 no discount, units 11-30 get 10% off, units 31 and above get 20% off.\n"
            "Then take a $15.00 coupon off the discounted subtotal. "
            "Then add 7.25% sales tax on the amount after the coupon. "
            "Round the tax to the nearest cent (half up) before adding it.\n"
            "What is the invoice total in dollars? Give the number only, with two decimals."
        ),
        "expected": "430.76",
        "kind": "money",
    },
```

The other five are a refund decision under a policy with an exception, a business-day due date with holidays, a field extraction plus a date transform, an eligibility rule with a date window, and a ranking with tie rules.

### Step 2: grade with code, not with a model

The grader reads only the last `ANSWER:` line, normalises it and compares it with the expected value. A missing line is a fail. No model judges another model, so the variance measured is the agent's own.

```python
def grade(task, reply):
    """Return (passed, parsed_value). Missing ANSWER line = fail."""
    value = final_answer(reply)
    if value is None:
        return False, None
    got = normalise(value, task["kind"])
    want = normalise(task["expected"], task["kind"])
    return got == want, value
```

### Step 3: run every task n times, each trial a fresh call

Each trial is a new single-turn request, so nothing carries over between trials. Every reply is logged to `trials.jsonl` for inspection.

```python
            for trial in range(1, args.n + 1):
                # Fresh single-turn call per trial: nothing carries over.
                reply = generate(args.model, task["prompt"] + "\n\n" + FORMAT_RULE, args.temperature)
                passed, value = grade(task, reply)
                c += passed
```

### Step 4: compute both measures from the counts

```python
def pass_at_k(n, c, k):
    return 1 - comb(n - c, k) / comb(n, k)


def pass_hat_k(n, c, k):
    return comb(c, k) / comb(n, k)
```

### Step 5: run it and read the output

```bash
export GEMINI_API_KEY=your-key
python run_eval.py
```

The real output of the final run (snapshot-1.png):

```
model        gemini-3.5-flash-lite
temperature  0.7
trials       n = 8 per task, 6 tasks, 48 calls

per task (passes c of n)
  refund         8 of 8   ########
  invoice        7 of 8   #######.
  business_days  8 of 8   ########
  extract        8 of 8   ########
  eligibility    8 of 8   ########
  ranking        8 of 8   ########
  overall per-trial pass rate: 47/48 = 97.9%

  k    pass@k   pass^k
  1      97.9%    97.9%
  3     100.0%    93.8%
  5     100.0%    89.6%
  8     100.0%    83.3%
```

What to look for: at k = 1 both columns read 97.9%. As k grows, pass@k reaches 100% because every task passed at least once, while pass^k falls to 83.3% at k = 8. All of that drop comes from one task: the invoice task at 7 of 8 has a pass^8 of 0, which costs the six-task average about 17 points. The per-trial rate hides which task is flaky; the per-task counts show it.

### Step 6: read the failed trial

`trials.jsonl` keeps every reply. The eight invoice trials (snapshot-2.png) show seven replies ending `ANSWER: 430.76` and one ending `ANSWER: 441.48`. In that eighth reply the model wrote `20 \times 11.16 = \$233.20` instead of 223.20, then carried the slip through the coupon and the tax. Same prompt, same model, same settings: one call in eight went wrong.

https://github.com/mkasid/tech-learnings/tree/main/pass-k-reliability

## Things to watch

- **Calibration, disclosed.** A pilot run of the first task set passed all 48 trials (100%), so both measures read 100% at every k. Each task then got one extra twist and the full 48 trials were run again. That final run is the one shown, and it still landed high at 97.9%, above the middle range that was aimed for. Both runs are in the code folder; no trials were dropped.
- **Six tasks is a small sample.** One flaky task moves the average pass^8 by about 17 points. Treat these numbers as a demonstration of the method, not a measurement of the model.
- **Report the settings.** Always state n, k, the exact model id and the temperature next to any number, or the number cannot be compared with anything. Lower temperature usually helps consistency but does not guarantee it, and inputs, tools and users vary too.
- **Deterministic graders have limits.** A correct answer in the wrong format counts as a fail. Read failed replies before blaming the model.
- **Repeated trials cost more.** This run took 48 calls, plus 48 for the pilot. Choose n and k to match how many people or records each run reaches, rather than copying a benchmark.

## Try it

Pick one task your agent already handles. Run it eight times with the same input, count the passes, and compute pass^k for k = 3 from those counts before trusting a single green run.

## References

- Chen, M. et al. (2021). Evaluating Large Language Models Trained on Code. The Codex and HumanEval paper that defined pass@k. https://arxiv.org/abs/2107.03374
- Yao, S., Shinn, N., Razavi, P. and Narasimhan, K. (2024). tau-bench: A Benchmark for Tool-Agent-User Interaction in Real-World Domains. The paper that proposed pass^k. https://arxiv.org/abs/2406.12045

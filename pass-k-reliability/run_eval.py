"""Repeated-trial eval: run every task n times against a real Gemini model,
grade each reply with code, then report pass@k and pass^k.

    pass@k  = chance that at least one of k trials passes   (capability)
    pass^k  = chance that all k trials pass                  (reliability)

Per task, with n trials and c passes (C = binomial coefficient):
    pass@k = 1 - C(n - c, k) / C(n, k)
    pass^k = C(c, k) / C(n, k)
Both are averaged across tasks. This needs n >= k.

Usage:
    export GEMINI_API_KEY=your-key
    python run_eval.py                 # n=8, temperature 0.7
    python run_eval.py --n 8 --temperature 0.7 --model gemini-3.5-flash-lite
"""
import argparse
import json
import time
from math import comb

from gemini import generate
from tasks import FORMAT_RULE, TASKS, grade


def pass_at_k(n, c, k):
    return 1 - comb(n - c, k) / comb(n, k)


def pass_hat_k(n, c, k):
    return comb(c, k) / comb(n, k)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--model", default="gemini-3.5-flash-lite")
    ap.add_argument("--temperature", type=float, default=0.7)
    ap.add_argument("--n", type=int, default=8)
    ap.add_argument("--ks", default="1,3,5,8")
    ap.add_argument("--pause", type=float, default=4.5, help="seconds between calls (free-tier rate limit)")
    ap.add_argument("--trials-out", default="trials.jsonl")
    args = ap.parse_args()
    ks = [int(k) for k in args.ks.split(",")]
    assert all(k <= args.n for k in ks), "every k must be <= n"

    counts = {}
    with open(args.trials_out, "w", encoding="utf-8") as log:
        for task in TASKS:
            c = 0
            for trial in range(1, args.n + 1):
                # Fresh single-turn call per trial: nothing carries over.
                reply = generate(args.model, task["prompt"] + "\n\n" + FORMAT_RULE, args.temperature)
                passed, value = grade(task, reply)
                c += passed
                log.write(json.dumps({"task": task["id"], "trial": trial, "answer": value,
                                      "expected": task["expected"], "pass": passed,
                                      "reply": reply}, ensure_ascii=False) + "\n")
                log.flush()
                time.sleep(args.pause)
            counts[task["id"]] = c

    total_calls = args.n * len(TASKS)
    passes = sum(counts.values())
    print(f"model        {args.model}")
    print(f"temperature  {args.temperature}")
    print(f"trials       n = {args.n} per task, {len(TASKS)} tasks, {total_calls} calls")
    print()
    print("per task (passes c of n)")
    for tid, c in counts.items():
        bar = "#" * c + "." * (args.n - c)
        print(f"  {tid:<14} {c} of {args.n}   {bar}")
    print(f"  overall per-trial pass rate: {passes}/{total_calls} = {passes / total_calls:.1%}")
    print()
    print("  k    pass@k   pass^k")
    for k in ks:
        at = sum(pass_at_k(args.n, c, k) for c in counts.values()) / len(counts)
        hat = sum(pass_hat_k(args.n, c, k) for c in counts.values()) / len(counts)
        print(f"  {k:<4} {at:7.1%}  {hat:7.1%}")


if __name__ == "__main__":
    main()

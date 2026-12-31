"""Six small tasks, each with one twist and a deterministic code grader.

Every prompt asks the model to finish with one line "ANSWER: <value>".
The grader reads only that line, normalises it, and compares it with the
expected value. No model judges another model, so any variance measured is
the model's own.
"""
import re

FORMAT_RULE = (
    "Think it through briefly. Then end your reply with exactly one final line "
    "in this form and nothing after it:\nANSWER: <value>"
)

TASKS = [
    {
        "id": "refund",
        "prompt": (
            "Store refund policy:\n"
            "1. Items can be refunded within 30 days of delivery.\n"
            "2. Opened electronics can be refunded only within 14 days of delivery.\n"
            "3. Exception: a defective item can be refunded within 90 days of delivery, "
            "whatever rules 1 and 2 say.\n"
            "Case: wireless headphones (electronics), opened, delivered on March 3. "
            "The customer asks for a refund on April 2 because the left ear cup stopped working.\n"
            "Should the agent approve the refund? Answer REFUND or DENY."
        ),
        "expected": "REFUND",
        "kind": "word",
    },
    {
        "id": "invoice",
        "prompt": (
            "Invoice: 37 units at $12.40 each.\n"
            "Tiered discount, applied per unit band (not to the whole order): "
            "units 1-10 no discount, units 11-30 get 10% off, units 31 and above get 20% off.\n"
            "Then add 7.25% sales tax on the discounted subtotal. "
            "Round the tax to the nearest cent (half up) before adding it.\n"
            "What is the invoice total in dollars? Give the number only, with two decimals."
        ),
        "expected": "446.85",
        "kind": "money",
    },
    {
        "id": "business_days",
        "prompt": (
            "A support ticket opened on Thursday 2026-12-24 must be closed within "
            "5 business days. Business days are Monday to Friday. "
            "Holidays (not business days): 2026-12-25 and 2027-01-01. "
            "Day 1 is the first business day after the ticket was opened.\n"
            "What is the due date? Give it as YYYY-MM-DD."
        ),
        "expected": "2027-01-04",
        "kind": "date",
    },
    {
        "id": "extract",
        "prompt": (
            "Record: Customer: dr. maria-elena o'neil | Joined: 03/07/2019 (format DD/MM/YYYY) | Plan: PRO-annual\n"
            "Return the customer's last name in capital letters, a space, then the join "
            "date as YYYY-MM. Example of the shape: SMITH 2020-01"
        ),
        "expected": "O'NEIL 2019-07",
        "kind": "text",
    },
    {
        "id": "eligibility",
        "prompt": (
            "Offer rule: the account must have been opened before 2025-07-01, and it must have "
            "no missed payments in the 12 months before 2026-12-31 (that is, from 2025-12-31 "
            "to 2026-12-31).\n"
            "Account: opened 2025-06-30. One missed payment, on 2025-12-30. No other missed payments.\n"
            "Answer ELIGIBLE or INELIGIBLE."
        ),
        "expected": "ELIGIBLE",
        "kind": "word",
    },
    {
        "id": "ranking",
        "prompt": (
            "Rank sales reps by revenue, highest first. If revenue is tied, the rep with fewer "
            "refunds ranks higher. If that is also tied, order alphabetically by name.\n"
            "Ana: revenue 5400, refunds 3\n"
            "Ben: revenue 6100, refunds 1\n"
            "Chen: revenue 5400, refunds 2\n"
            "Dev: revenue 5400, refunds 2\n"
            "Eli: revenue 4900, refunds 0\n"
            "Who is ranked 3rd? Give the name only."
        ),
        "expected": "Dev",
        "kind": "word",
    },
]

ANSWER_LINE = re.compile(r"^\s*\**\s*ANSWER\s*:\s*(.+?)\s*\**\s*$", re.IGNORECASE | re.MULTILINE)


def final_answer(reply):
    """The value on the last 'ANSWER:' line, or None if the line is missing."""
    found = ANSWER_LINE.findall(reply or "")
    return found[-1].strip() if found else None


def normalise(value, kind):
    v = value.strip().strip("`*\"").strip()
    if kind == "money":
        v = v.replace("$", "").replace(",", "").strip()
        try:
            return f"{float(v):.2f}"
        except ValueError:
            return v
    if kind == "word":
        return v.rstrip(".").upper()
    if kind == "text":
        return " ".join(v.replace("\u2019", "'").split()).upper()
    return v  # date: exact string


def grade(task, reply):
    """Return (passed, parsed_value). Missing ANSWER line = fail."""
    value = final_answer(reply)
    if value is None:
        return False, None
    got = normalise(value, task["kind"])
    want = normalise(task["expected"], task["kind"])
    return got == want, value

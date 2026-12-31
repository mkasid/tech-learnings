"""Minimal Gemini client using only the Python standard library.

The API key is read from the GEMINI_API_KEY environment variable and is never
printed or written anywhere. Each call is a fresh, single-turn request: no
conversation state is shared between trials.
"""
import json
import os
import time
import urllib.error
import urllib.request

API = "https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent"


def generate(model, prompt, temperature, retries=6):
    key = os.environ.get("GEMINI_API_KEY")
    if not key:
        raise SystemExit("Set GEMINI_API_KEY in the environment first.")
    body = json.dumps({
        "contents": [{"role": "user", "parts": [{"text": prompt}]}],
        "generationConfig": {"temperature": temperature},
    }).encode()
    req = urllib.request.Request(
        API.format(model=model), data=body,
        headers={"Content-Type": "application/json", "x-goog-api-key": key},
    )
    wait = 5
    for attempt in range(retries):
        try:
            with urllib.request.urlopen(req, timeout=120) as r:
                data = json.load(r)
            parts = data["candidates"][0].get("content", {}).get("parts", [])
            return "".join(p.get("text", "") for p in parts if not p.get("thought"))
        except urllib.error.HTTPError as e:
            # 429 = free-tier rate limit, 5xx = temporary server error: wait and retry.
            if e.code in (429, 500, 502, 503, 504) and attempt < retries - 1:
                time.sleep(wait)
                wait = min(wait * 2, 60)
                continue
            raise RuntimeError(f"Gemini call failed with HTTP {e.code}") from None
        except (urllib.error.URLError, TimeoutError):
            if attempt < retries - 1:
                time.sleep(wait)
                wait = min(wait * 2, 60)
                continue
            raise RuntimeError("Gemini call failed: network error") from None

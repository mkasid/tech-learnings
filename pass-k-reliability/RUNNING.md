# pass@k versus pass^k: a repeated-trial eval in plain Python

Runs six small tasks against a real Google Gemini model, eight independent trials per task, grades every reply with code, and prints pass@k (at least one of k trials passes) and pass^k (all k trials pass) for k = 1, 3, 5, 8.

## Requirements

- Python 3.9 or newer. No packages to install: the example uses only the standard library.
- A Gemini API key (the free tier works) in the `GEMINI_API_KEY` environment variable. The key is read from the environment only and is never printed or written to a file.

## Run

```bash
export GEMINI_API_KEY=your-key
python run_eval.py
```

Options: `--model` (default `gemini-3.5-flash-lite`), `--temperature` (default `0.7`), `--n` (trials per task, default `8`), `--ks` (default `1,3,5,8`), `--pause` (seconds between calls, default `4.5`, to stay inside free-tier rate limits), `--trials-out` (default `trials.jsonl`, one line per trial with the full reply).

A full run is 48 model calls and takes a few minutes on the free tier.

## Files

- `tasks.py`: the six tasks, the required `ANSWER:` line, and the deterministic grader.
- `gemini.py`: a minimal Gemini client (standard library `urllib`), one fresh single-turn call per trial.
- `run_eval.py`: the trial loop and the two estimators.
- `run-output.txt` and `trials.jsonl`: the output of the final run shown in the tutorial.
- `run-output-pilot.txt` and `trials-pilot.jsonl`: the pilot run with the first version of the tasks (`tasks_pilot_version.py`). Every pilot trial passed, so each task got one extra twist before the final run.

Results vary between runs: the model samples at temperature 0.7, so a rerun will give different counts.

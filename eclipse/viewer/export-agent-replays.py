"""Generate independent, offline trace replays from the original JSON fixtures."""
import argparse
import csv
import json
from pathlib import Path


VIEWER = Path(__file__).resolve().parent
DEFAULT_FIXTURES = VIEWER.parent.parent / "trajectory_sampling/data/samples_tiny"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--fixtures", type=Path, default=DEFAULT_FIXTURES)
    parser.add_argument("--out", type=Path, default=VIEWER.parent / "output")
    args = parser.parse_args()
    models = {}
    manifest = args.fixtures / "manifest.csv"
    if manifest.is_file():
        with manifest.open(encoding="utf-8", newline="") as source:
            models = {row["file"]: row.get("model") for row in csv.DictReader(source)}
    pages = {}
    for agent, fixture_dir in (("swe-agent", "swe_agent"), ("openhands", "openhands")):
        fixtures = []
        for path in sorted((args.fixtures / fixture_dir).glob("*.json")):
            raw = path.read_bytes().decode("utf-8")
            row = json.loads(raw)
            sidecar = row.get("eval_logs_file")
            logs = None
            if sidecar:
                log_path = path.with_name(sidecar)
                if log_path.is_file():
                    logs = log_path.read_bytes().decode("utf-8")
            model = row.get("model_name") or models.get(f"{fixture_dir}/{path.name}")
            fixtures.append({"name": path.name, "raw": raw, "logs": logs, "model": model})
        if not fixtures:
            parser.error(f"No JSON fixtures found in {args.fixtures / fixture_dir}")
        # Escape HTML's script delimiter. The parsed strings retain the original bytes as text.
        payload = json.dumps(fixtures, ensure_ascii=True).replace("<", "\\u003c")
        template = (VIEWER / f"{agent}-replay.html").read_text(encoding="utf-8")
        pages[agent] = template.replace("/*__FIXTURES__*/", payload)
    args.out.mkdir(parents=True, exist_ok=True)
    for agent, page in pages.items():
        target = args.out / f"{agent}-replay.html"
        target.write_text(page, encoding="utf-8")
        print(target)


if __name__ == "__main__":
    main()

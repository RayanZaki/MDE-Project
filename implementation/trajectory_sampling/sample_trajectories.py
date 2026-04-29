#!/usr/bin/env python3
"""
One-off sampler for two Hugging Face coding-agent trajectory datasets:
  * nebius/SWE-agent-trajectories              (SWE-agent,  12 parquet shards, ~1.1 GB)
  * nebius/SWE-rebench-openhands-trajectories  (OpenHands,  1 parquet file,    ~2.1 GB)

Rows are saved EXACTLY as stored (all fields, no cleaning/reshaping, OpenHands tool-call
`arguments` stay raw strings). Only Arrow -> plain JSON type conversion is applied.

How to run (Python 3.10+):
    python3.12 -m venv .venv && source .venv/bin/activate
    pip install -r requirements.txt
    python sample_trajectories.py --n 60 --seed 42 --out data/samples

    python sample_trajectories.py --inspect-only     # Step 1 only (schema/stats/overlap report)
    python sample_trajectories.py --help             # all parameters (all have defaults)

Pipeline: (1) download parquet files with huggingface_hub (pinned to the current revision SHA),
(2) light pass with pyarrow column projection (ids / labels / exit status / nested
`trajectory.list.element.role` leaf for lengths / string lengths of patches and eval_logs),
(3) deterministic selection (seed 42), (4) stream only the selected rows in full,
(5) write files + manifest + README + REPORT, (6) verification pass, (7) samples_tiny copy.
"""
from __future__ import annotations

import argparse
import csv
import datetime as dt
import difflib
import hashlib
import json
import math
import re
import shutil
import sys
import time
from collections import Counter, defaultdict
from pathlib import Path

import numpy as np
import pandas as pd
import pyarrow as pa
import pyarrow.compute as pc
import pyarrow.parquet as pq
from huggingface_hub import HfApi, hf_hub_download

# --------------------------------------------------------------------------------------
# Dataset descriptions. Column names are the *expected* ones; they are verified against the
# real schema at runtime (missing / extra fields are reported, never guessed).
# --------------------------------------------------------------------------------------
DATASETS = {
    "swe_agent": dict(
        repo="nebius/SWE-agent-trajectories",
        subdir="swe_agent",
        pretty="SWE-agent",
        card_rows=80036,
        id_col="instance_id", model_col="model_name", fixed_model=None,
        success_col="target", exit_col="exit_status", traj_col="trajectory",
        patch_col="generated_patch", eval_col="eval_logs",
        repo_col=None, traj_id_col=None,
        expected=["instance_id", "model_name", "target", "trajectory", "exit_status",
                  "generated_patch", "eval_logs"],
    ),
    "openhands": dict(
        repo="nebius/SWE-rebench-openhands-trajectories",
        subdir="openhands",
        pretty="OpenHands",
        card_rows=67074,
        id_col="instance_id", model_col=None,
        fixed_model="Qwen3-Coder-480B-A35B-Instruct",
        success_col="resolved", exit_col="exit_status", traj_col="trajectory",
        patch_col="model_patch", eval_col=None,
        repo_col="repo", traj_id_col="trajectory_id",
        expected=["trajectory_id", "instance_id", "repo", "trajectory", "model_patch",
                  "exit_status", "resolved", "gen_tests_correct", "pred_passes_gen_test"],
    ),
}
NONFINITE_REPLACED = Counter()  # NaN/inf -> null conversions (JSON cannot represent them)


def log(*a):
    print(*a, file=sys.stderr, flush=True)


# --------------------------------------------------------------------------------------
# CLI
# --------------------------------------------------------------------------------------
def parse_args():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--out", default="data/samples", help="output directory for the sample")
    ap.add_argument("--tiny-out", default=None, help="default: <out>/../samples_tiny")
    ap.add_argument("--work-dir", default="data/cache", help="cache for the light-pass table")
    ap.add_argument("--cache-dir", default=None, help="HF download cache (default: ~/.cache/huggingface)")
    ap.add_argument("--seed", type=int, default=42)
    ap.add_argument("--n", type=int, default=60, help="trajectories per dataset")
    ap.add_argument("--success-frac", type=float, default=0.5, help="fraction of successful rows")
    ap.add_argument("--n-long", type=int, default=5, help="long trajectories per dataset")
    ap.add_argument("--n-edge", type=int, default=4, help="edge cases per dataset (empty patch/trajectory)")
    ap.add_argument("--max-per-repo", type=int, default=3)
    ap.add_argument("--max-both", type=int, default=15, help="max in_both rows per dataset")
    ap.add_argument("--min-items", type=int, default=4, help="min trajectory items for regular rows")
    ap.add_argument("--exit-diversity", action="store_true",
                    help="also spread picks across exit_status values (over-weights rare error statuses; default off)")
    ap.add_argument("--short-max-quantile", type=float, default=0.75,
                    help="regular rows have n_items <= this quantile (short-to-medium)")
    ap.add_argument("--long-min-quantile", type=float, default=0.90)
    ap.add_argument("--long-max-quantile", type=float, default=0.99,
                    help="cap so 'long' stays openable (excludes extreme outliers)")
    ap.add_argument("--eval-logs-inline-max", type=int, default=100_000,
                    help="eval_logs longer than this many chars go to a sibling .eval_logs.txt")
    ap.add_argument("--tiny-n", type=int, default=5, help="rows per dataset in samples_tiny")
    ap.add_argument("--verify-reread", type=int, default=5, help="rows per dataset re-read from source")
    ap.add_argument("--revision-swe-agent", default=None, help="HF revision (default: current main SHA)")
    ap.add_argument("--revision-openhands", default=None, help="HF revision (default: current main SHA)")
    ap.add_argument("--refresh-light", action="store_true", help="ignore cached light-pass tables")
    ap.add_argument("--inspect-only", action="store_true", help="run Step 1 only")
    return ap.parse_args()


# --------------------------------------------------------------------------------------
# Small helpers
# --------------------------------------------------------------------------------------
def to_plain(o):
    """Arrow/numpy/pandas scalars -> plain JSON types. NaN/inf -> None (JSON has no NaN)."""
    if isinstance(o, dict):
        return {k: to_plain(v) for k, v in o.items()}
    if isinstance(o, (list, tuple)):
        return [to_plain(v) for v in o]
    if isinstance(o, np.generic):
        o = o.item()
    if isinstance(o, float) and not math.isfinite(o):
        NONFINITE_REPLACED["count"] += 1
        return None
    return o


def row_hash(row) -> str:
    s = json.dumps(row, sort_keys=True, ensure_ascii=False, separators=(",", ":"), allow_nan=False)
    return hashlib.sha256(s.encode("utf-8")).hexdigest()


def safe(s: str) -> str:
    return re.sub(r"[^A-Za-z0-9._-]", "_", str(s))


def type_repr(t, depth=0):
    if pa.types.is_list(t) or pa.types.is_large_list(t):
        return f"list<{type_repr(t.value_type, depth)}>"
    if pa.types.is_struct(t):
        if depth >= 2:
            return f"struct<{t.num_fields} fields>"
        return "struct<" + ", ".join(f"{f.name}: {type_repr(f.type, depth + 1)}" for f in t) + ">"
    return str(t)


def md_table(headers, rows):
    out = ["| " + " | ".join(map(str, headers)) + " |", "|" + "|".join("---" for _ in headers) + "|"]
    for r in rows:
        out.append("| " + " | ".join(str(c).replace("|", "\\|").replace("\n", " ") for c in r) + " |")
    return "\n".join(out)


class Report:
    def __init__(self):
        self.lines = []

    def add(self, text=""):
        print(text)
        self.lines.append(text)

    def table(self, headers, rows):
        self.add(md_table(headers, rows))
        self.add()

    def text(self):
        return "\n".join(self.lines) + "\n"


def dist_row(name, s):
    s = pd.Series(s).dropna()
    if s.empty:
        return [name, "-", "-", "-", "-", "-"]
    return [name, f"{s.min():,.0f}", f"{s.median():,.0f}", f"{s.quantile(0.9):,.0f}",
            f"{s.max():,.0f}", f"{s.mean():,.0f}"]


DIST_HEAD = ["what", "min", "median", "p90", "max", "mean"]


# --------------------------------------------------------------------------------------
# Download + schema
# --------------------------------------------------------------------------------------
def fetch_files(key, cfg, revision, cache_dir):
    api = HfApi()
    sha = api.dataset_info(cfg["repo"], revision=revision).sha
    files = sorted(f for f in api.list_repo_files(cfg["repo"], repo_type="dataset", revision=sha)
                   if f.endswith(".parquet"))
    log(f"[{key}] {cfg['repo']} @ {sha[:10]}: {len(files)} parquet file(s)")
    paths = [hf_hub_download(cfg["repo"], f, repo_type="dataset", revision=sha, cache_dir=cache_dir)
             for f in files]
    return sha, files, [Path(p) for p in paths]


def check_columns(key, cfg, schema):
    actual = list(schema.names)
    missing = [c for c in cfg["expected"] if c not in actual]
    extra = [c for c in actual if c not in cfg["expected"]]
    hints = {m: difflib.get_close_matches(m, actual, n=1, cutoff=0.8) for m in missing}
    needed = [cfg[k] for k in ("id_col", "success_col", "exit_col", "traj_col", "patch_col") if cfg[k]]
    needed += [cfg[k] for k in ("model_col", "eval_col", "repo_col", "traj_id_col") if cfg[k]]
    bad = [c for c in needed if c not in actual]
    if bad:
        sys.exit(f"[{key}] columns the sampler depends on are missing: {bad}; actual columns: {actual}")
    return missing, extra, hints


# --------------------------------------------------------------------------------------
# Light pass (column projection only; trajectory text is never loaded)
# --------------------------------------------------------------------------------------
def light_scan(key, cfg, paths):
    c = cfg
    base = [x for x in (c["id_col"], c["model_col"], c["success_col"], c["exit_col"],
                        c["repo_col"], c["traj_id_col"]) if x]
    leaf = f'{c["traj_col"]}.list.element.role'  # only the role leaf -> cheap length
    parts, t0 = [], time.time()
    for fi, path in enumerate(paths):
        pf = pq.ParquetFile(path)
        for rg in range(pf.metadata.num_row_groups):
            t = pf.read_row_group(rg, columns=base + [leaf])
            n = t.num_rows
            d = {"file_idx": [fi] * n, "row_group": [rg] * n, "row_in_group": list(range(n)),
                 "instance_id": t[c["id_col"]].to_pylist(),
                 "success_raw": t[c["success_col"]].to_pylist(),
                 "exit_status": t[c["exit_col"]].to_pylist(),
                 "n_items": pc.list_value_length(t[c["traj_col"]]).fill_null(0).to_pylist()}
            d["model"] = t[c["model_col"]].to_pylist() if c["model_col"] else [c["fixed_model"]] * n
            d["repo_field"] = t[c["repo_col"]].to_pylist() if c["repo_col"] else [None] * n
            d["trajectory_id"] = t[c["traj_id_col"]].to_pylist() if c["traj_id_col"] else [None] * n
            p = pf.read_row_group(rg, columns=[c["patch_col"]])[c["patch_col"]]
            d["patch_null"] = p.is_null().to_pylist()
            d["patch_chars"] = pc.utf8_length(p).fill_null(0).to_pylist()
            d["patch_empty"] = pc.equal(pc.utf8_length(pc.utf8_trim_whitespace(p)).fill_null(0), 0).to_pylist()
            if c["eval_col"]:
                e = pf.read_row_group(rg, columns=[c["eval_col"]])[c["eval_col"]]
                d["eval_null"] = e.is_null().to_pylist()
                d["eval_chars"] = pc.utf8_length(e).fill_null(0).to_pylist()
                del e
            else:
                d["eval_null"] = [True] * n
                d["eval_chars"] = [0] * n
            parts.append(pd.DataFrame(d))
            del t, p
        log(f"[{key}] light pass: file {fi + 1}/{len(paths)} done ({time.time() - t0:.0f}s)")
    df = pd.concat(parts, ignore_index=True)
    df["resolved"] = df["success_raw"].map(lambda v: v is True or v == 1)
    if cfg["repo_col"]:
        df["repo_key"] = df["repo_field"].map(lambda r: str(r).replace("/", "__"))
    else:  # SWE-agent has no repo field: derive "owner__repo" from "owner__repo-<issue>" (sampling key only)
        df["repo_key"] = df["instance_id"].map(lambda s: str(s).rsplit("-", 1)[0])
    df["patch_empty"] = df["patch_empty"] | df["patch_null"]
    return df


def get_light(key, cfg, paths, sha, args):
    cache = Path(args.work_dir) / f"light_{key}_{sha[:10]}.parquet"
    if cache.exists() and not args.refresh_light:
        log(f"[{key}] using cached light table {cache}")
        return pd.read_parquet(cache)
    df = light_scan(key, cfg, paths)
    cache.parent.mkdir(parents=True, exist_ok=True)
    df.to_parquet(cache)
    return df


# --------------------------------------------------------------------------------------
# Step 1: inspection report
# --------------------------------------------------------------------------------------
def inspect_dataset(R, key, cfg, sha, files, paths, df):
    pf = pq.ParquetFile(paths[0])
    schema = pf.schema_arrow
    n_rows = sum(pq.ParquetFile(p).metadata.num_rows for p in paths)
    missing, extra, hints = check_columns(key, cfg, schema)
    R.add(f"## {cfg['pretty']} - `{cfg['repo']}`")
    R.add()
    R.add(f"- Revision: `{sha}`")
    R.add(f"- Parquet files: {len(files)} ({', '.join(Path(f).name for f in files[:2])}{', ...' if len(files) > 2 else ''})")
    R.add(f"- Rows: **{n_rows:,}** (dataset card says {cfg['card_rows']:,}"
          f"{'; matches' if n_rows == cfg['card_rows'] else '; MISMATCH'})")
    assert n_rows == len(df), (n_rows, len(df))
    R.add()
    R.add("### Schema (top-level fields; nested structs abbreviated)")
    R.add()
    R.table(["field", "type"], [[f.name, f"`{type_repr(f.type)}`"] for f in schema])
    if missing or extra:
        R.add("**Schema differences vs. expected fields:**")
        R.add()
        for m in missing:
            h = hints[m]
            R.add(f"- expected `{m}` is MISSING" + (f"; closest actual field: `{h[0]}` (using the actual name)" if h else ""))
        for e in extra:
            R.add(f"- unexpected extra field `{e}` (kept in saved rows)")
        R.add()
    else:
        R.add("All expected fields are present; no extra fields.")
        R.add()
    if key == "openhands":
        R.add("Notes: `gen_tests_correct` / `pred_passes_gen_tests` are nullable **double**, not int as the card says; "
              "`tools` is the per-row tool schema list (about 15k chars per row, not in the card's field table). "
              "No per-row model column: model = Qwen3-Coder-480B-A35B-Instruct (from the dataset card).")
        R.add()
    R.add("### Labels and exit status")
    R.add()
    R.add(f"Success label `{cfg['success_col']}` raw values: " +
          ", ".join(f"`{k}`: {v:,}" for k, v in Counter(df['success_raw'].map(repr)).most_common()))
    R.add()
    ex = df.groupby("exit_status", dropna=False).agg(n=("resolved", "size"), resolved=("resolved", "sum")).sort_values("n", ascending=False)
    R.add(f"`exit_status`: {len(ex)} distinct values")
    R.add()
    R.table(["exit_status", "count", "share", "resolved"],
            [[str(i)[:100], f"{r.n:,}", f"{r.n / len(df):.1%}", f"{int(r.resolved):,}"] for i, r in ex.head(15).iterrows()])
    if key == "swe_agent":
        m = df.groupby("model").agg(n=("resolved", "size"), resolved=("resolved", "sum"))
        R.add(f"Distinct `model_name` values: **{len(m)}**")
        R.add()
        R.table(["model_name", "rows", "resolved", "resolve rate"],
                [[i, f"{r.n:,}", f"{int(r.resolved):,}", f"{r.resolved / r.n:.1%}"] for i, r in m.iterrows()])
    R.add("### Distributions")
    R.add()
    rows = [dist_row("trajectory items (all)", df.n_items),
            dist_row("trajectory items (resolved)", df.n_items[df.resolved]),
            dist_row("trajectory items (unresolved)", df.n_items[~df.resolved]),
            dist_row(f"{cfg['patch_col']} chars (all)", df.patch_chars),
            dist_row(f"{cfg['patch_col']} chars (non-empty only)", df.patch_chars[~df.patch_empty])]
    if cfg["eval_col"]:
        rows.append(dist_row(f"{cfg['eval_col']} chars (non-null)", df.eval_chars[~df.eval_null]))
    R.table(DIST_HEAD, rows)
    R.add(f"- trajectories with 0 items: {(df.n_items == 0).sum():,}")
    R.add(f"- patch null: {df.patch_null.sum():,}; patch null or whitespace-only: {df.patch_empty.sum():,}")
    if cfg["eval_col"]:
        R.add(f"- eval_logs null: {df.eval_null.sum():,}; eval_logs > 1,000,000 chars: {(df.eval_chars > 1_000_000).sum():,}"
              f"; > 100,000 chars: {(df.eval_chars > 100_000).sum():,}")
    else:
        R.add("- no eval_logs field in this dataset")
    R.add("- `n_items` = length of the `trajectory` list (SWE-agent: includes the system-prompt item; "
          "OpenHands: all messages incl. tool messages)")
    R.add()
    n_repo = df.repo_key.nunique()
    R.add(f"- distinct instance_ids: {df.instance_id.nunique():,}")
    if cfg["repo_col"]:
        R.add(f"- distinct repos (`{cfg['repo_col']}` field): {n_repo:,}")
    else:
        R.add(f"- distinct repos: {n_repo:,} (NO repo field in this dataset; derived from instance_id "
              "`owner__repo-<n>` and used only as a sampling key, never written into rows; the dataset "
              "card's comparison table reports 1,202 repos, so treat the derived count as approximate)")
    R.add()


def report_overlap(R, dfs):
    a, b = dfs["swe_agent"], dfs["openhands"]
    ia, ib = set(a.instance_id), set(b.instance_id)
    both = ia & ib
    R.add("## Overlap between the two datasets")
    R.add()
    R.add(f"- instance_ids in SWE-agent: {len(ia):,}; in OpenHands: {len(ib):,}")
    R.add(f"- **instance_ids in BOTH: {len(both):,}**" + ("" if both else " (none: no same-task comparison possible)"))
    R.add(f"- rows with an overlapping instance_id: SWE-agent {a.instance_id.isin(both).sum():,}, "
          f"OpenHands {b.instance_id.isin(both).sum():,}")
    ra, rb = set(a.repo_key), set(b.repo_key)
    R.add(f"- repos in both (SWE-agent repo derived from instance_id): {len(ra & rb):,}")
    R.add()
    return both


# --------------------------------------------------------------------------------------
# Step 2: selection
# --------------------------------------------------------------------------------------
class Picker:
    """Greedy picker enforcing class quotas, balancing (resolved, model), and spreading repos / exit statuses."""

    def __init__(self, df, quota, cap, rng, exit_diversity=False):
        self.df, self.cap, self.rng, self.exit_div = df, cap, rng, exit_diversity
        self.remaining = dict(quota)
        self.chosen, self.chosen_set, self.info = [], set(), {}
        self.repo_n, self.exit_n, self.inst_n, self.gk_n = Counter(), Counter(), Counter(), Counter()
        self.relaxed = Counter()

    def pick(self, cands, k, bucket, note=None):
        got = 0
        while got < k:
            pool = cands[~cands.index.isin(self.chosen_set)]
            open_cls = [c for c in (True, False) if self.remaining[c] > 0]
            pool = pool[pool.resolved.isin(open_cls)]
            if pool.empty:
                break
            rc = pool.repo_key.map(lambda r: self.repo_n.get(r, 0)).to_numpy()
            ic = pool.instance_id.map(lambda r: self.inst_n.get(r, 0)).to_numpy()
            tiers = [((rc < self.cap) & (ic == 0), None),
                     (rc < self.cap, "instance_id repeated"),
                     (ic == 0, "repo cap relaxed"),
                     (np.ones(len(pool), bool), "repo cap + instance uniqueness relaxed")]
            for mask, relax in tiers:
                if mask.any():
                    break
            sub, rcs = pool[mask], rc[mask]
            pairs = sorted((bool(r), m) for r, m in
                           sub[["resolved", "model"]].drop_duplicates().itertuples(index=False, name=None))
            counts = [self.gk_n[p] for p in pairs]
            opts = [p for p, c in zip(pairs, counts) if c == min(counts)]
            gk = opts[int(self.rng.integers(len(opts)))]
            m = ((sub.resolved == gk[0]) & (sub.model == gk[1])).to_numpy()
            sub2, rc2 = sub[m], rcs[m]
            ec2 = (sub2.exit_status.map(lambda r: self.exit_n.get(r, 0)).to_numpy()
                   if self.exit_div else np.zeros(len(sub2), int))
            gid = sub2.index[int(np.lexsort((sub2["rand"].to_numpy(), ec2, rc2))[0])]
            row = self.df.loc[gid]
            self.chosen.append(gid)
            self.chosen_set.add(gid)
            self.repo_n[row.repo_key] += 1
            self.exit_n[row.exit_status] += 1
            self.inst_n[row.instance_id] += 1
            self.gk_n[(bool(row.resolved), row.model)] += 1
            self.remaining[bool(row.resolved)] -= 1
            notes = [n for n in (note, relax) if n]
            self.info[gid] = {"bucket": bucket, "notes": notes}
            if relax:
                self.relaxed[relax] += 1
            got += 1
        return got

    def pick_pools(self, pools, k, bucket, note=None):
        got = 0
        for p in pools:
            if got >= k:
                break
            got += self.pick(p, k - got, bucket, note)
        return got


def prepare(df, overlap_ids, args, rng):
    df = df.copy()
    df["rand"] = rng.permutation(len(df))
    df["overlap"] = df.instance_id.isin(overlap_ids)
    df["regular"] = (df.n_items >= args.min_items) & ~df.patch_empty
    reg = df.n_items[df.regular]
    short_max = int(reg.quantile(args.short_max_quantile))
    long_min = max(int(reg.quantile(args.long_min_quantile)), short_max + 1)
    long_max = max(int(reg.quantile(args.long_max_quantile)), long_min)
    df["short"] = df.regular & (df.n_items <= short_max)
    df["long"] = df.regular & (df.n_items >= long_min) & (df.n_items <= long_max)
    df["length_class"] = np.where(df.long, "long", np.where(df.n_items <= short_max, "short_medium", "other"))
    return df, dict(short_max=short_max, long_min=long_min, long_max=long_max)


def shared_order(dfs, args, rng):
    """Same ordered list of candidate shared instance_ids for both datasets (variety of repos/outcomes)."""
    a, b = dfs["swe_agent"], dfs["openhands"]
    ids = sorted(set(a.instance_id[a.short]) & set(b.instance_id[b.short]))
    if not ids:
        return []
    ids = [ids[i] for i in rng.permutation(len(ids))]
    ok = set(a.instance_id[a.short & a.resolved]) | set(b.instance_id[b.short & b.resolved])
    repo_of = dict(zip(a.instance_id, a.repo_key))
    la, lb = [i for i in ids if i in ok], [i for i in ids if i not in ok]
    inter = [x for pair in zip(la, lb) for x in pair] + la[len(lb):] + lb[len(la):]  # alternate outcome-rich / other
    cnt, first, rest = Counter(), [], []
    for i in inter:
        r = repo_of[i]
        if cnt[r] < args.max_per_repo:
            cnt[r] += 1
            first.append(i)
        else:
            rest.append(i)
    return first + rest


def select(key, df, th, order, args, rng):
    n_s = round(args.n * args.success_frac)
    pk = Picker(df, {True: n_s, False: args.n - n_s}, args.max_per_repo, rng, args.exit_diversity)
    notover = ~df.overlap

    # 1) edge cases: empty trajectories / empty patches (fallback: rarest exit statuses)
    pools = {
        "empty_trajectory": df[df.n_items == 0],
        "empty_patch": df[(df.n_items > 0) & df.patch_empty],
    }

    def edge_pools(base, kind_note=None):
        out = []
        for lim in (th["short_max"], th["long_max"]):
            sel = base[base.n_items <= lim]
            out += [sel[~sel.overlap], sel]
        return out

    need = args.n_edge
    while need > 0:
        progressed = 0
        for kind, base in pools.items():
            if need <= 0:
                break
            g = pk.pick_pools(edge_pools(base), 1, "edge", f"edge:{kind}")
            need -= g
            progressed += g
        if not progressed:
            break
    edge_shortfall = need
    if need > 0:  # fallback so error-ish statuses still appear
        counts = df.exit_status.value_counts()
        rare, cum = [], 0
        for s, c in counts.sort_values().items():
            if cum + c > 0.02 * len(df):
                break
            rare.append(s)
            cum += c
        base = df[df.regular & df.exit_status.isin(rare)]
        need -= pk.pick_pools(edge_pools(base), need, "edge", "edge:rare_exit_status (fallback: not enough empty rows)")
    # 2) shared instance_ids (same task in both datasets)
    shared_ids = []
    if order and args.max_both > 0:
        q = {True: (args.max_both + 1) // 2, False: args.max_both // 2}
        got = {True: 0, False: 0}
        groups = {k: g for k, g in df[df.short & df.instance_id.isin(set(order[: args.max_both * 8]))].groupby("instance_id")}
        for iid in order[: args.max_both * 8]:
            if len(shared_ids) >= args.max_both:
                break
            rows = groups.get(iid)
            if rows is None or iid in pk.inst_n:
                continue
            avail = [c for c in (True, False) if (rows.resolved == c).any() and pk.remaining[c] > 0]
            if not avail:
                continue
            c = max(avail, key=lambda c: (q[c] - got[c], c))
            if pk.pick(rows[rows.resolved == c], 1, "shared", "shared_task"):
                got[c] += 1
                shared_ids.append(iid)
    # 3) long trajectories
    long_all = df[df.long]
    have = sum(df.loc[g, "length_class"] == "long" for g in pk.chosen)
    need_long = max(0, args.n_long - have)
    for cls, k in ((True, need_long // 2), (False, need_long - need_long // 2)):
        c = long_all[long_all.resolved == cls]
        need_long -= pk.pick_pools([c[~c.overlap], c], k, "long")
    if need_long > 0:
        need_long -= pk.pick_pools([long_all[~long_all.overlap], long_all], need_long, "long")
    # 4) fill with short-to-medium rows, per class
    for cls in (True, False):
        reg = df[df.regular & (df.resolved == cls)]
        sh = reg[reg.short]
        pk.pick_pools([sh[~sh.overlap], sh, reg[reg.n_items <= th["long_max"]]], pk.remaining[cls], "regular")
    return pk, shared_ids, edge_shortfall


# --------------------------------------------------------------------------------------
# Step 3: read selected rows (streaming) and write files
# --------------------------------------------------------------------------------------
def fetch_rows(paths, locs, batch_size=8):
    """locs: iterable of (file_idx, row_group, row_in_group) -> {loc: plain row dict}. Streams batches."""
    by_rg = defaultdict(set)
    for f, rg, r in locs:
        by_rg[(f, rg)].add(r)
    out = {}
    for (f, rg), want in sorted(by_rg.items()):
        want = sorted(want)
        pf = pq.ParquetFile(paths[f])
        off = 0
        for batch in pf.iter_batches(batch_size=batch_size, row_groups=[rg]):
            for r in want:
                if off <= r < off + batch.num_rows:
                    out[(f, rg, r)] = to_plain(batch.slice(r - off, 1).to_pylist()[0])
            off += batch.num_rows
            if off > want[-1]:
                break
    return out


def write_samples(key, cfg, df, pk, shared_ids, paths, out_dir, other_ids, args):
    sub = Path(out_dir) / cfg["subdir"]
    sub.mkdir(parents=True, exist_ok=True)
    for old in list(sub.glob("*")):
        old.unlink()
    locs = {g: (int(df.loc[g, "file_idx"]), int(df.loc[g, "row_group"]), int(df.loc[g, "row_in_group"])) for g in pk.chosen}
    rows = fetch_rows(paths, locs.values())
    manifest, index, used = [], [], set()
    for g in pk.chosen:
        r, loc = df.loc[g], locs[g]
        row = rows[loc]
        assert row[cfg["id_col"]] == r.instance_id and bool(row[cfg["success_col"]] in (True, 1)) == bool(r.resolved), \
            f"row/location mismatch for {r.instance_id} at {loc}"
        h = row_hash(row)
        if key == "swe_agent":
            stem = f"{safe(r.instance_id)}__{h[:10]}"
        else:
            stem = f"{safe(r.instance_id)}__{safe(r.trajectory_id)}"
        if stem in used:
            stem += f"-{loc[1]}-{loc[2]}"
        used.add(stem)
        doc, notes = row, [f"bucket={pk.info[g]['bucket']}", f"length={r.length_class}"] + pk.info[g]["notes"]
        ec = None
        if cfg["eval_col"] and isinstance(row.get(cfg["eval_col"]), str):
            ec = len(row[cfg["eval_col"]])
            if ec > args.eval_logs_inline_max:
                side = f"{stem}.eval_logs.txt"
                with open(sub / side, "w", encoding="utf-8", newline="") as fh:
                    fh.write(row[cfg["eval_col"]])
                doc = {}
                for k_, v_ in row.items():  # keep field order; add pointer right after eval_logs
                    doc[k_] = None if k_ == cfg["eval_col"] else v_
                    if k_ == cfg["eval_col"]:
                        doc["eval_logs_file"] = side
                notes.append(f"eval_logs in sibling file {side}")
        if r.patch_null:
            notes.append("patch=null")
        elif r.patch_empty:
            notes.append("patch=whitespace-only")
        if r.n_items == 0:
            notes.append("trajectory=empty")
        if key == "openhands":
            notes.append("model from dataset card, not a column")
        with open(sub / f"{stem}.json", "w", encoding="utf-8") as fh:
            fh.write(json.dumps(doc, ensure_ascii=False, indent=2, allow_nan=False))
        rel = f"{cfg['subdir']}/{stem}.json"
        manifest.append(dict(dataset=key, file=rel, instance_id=r.instance_id, model=r.model,
                             resolved=str(bool(r.resolved)).lower(), exit_status=r.exit_status,
                             n_trajectory_items=int(r.n_items), patch_chars=int(r.patch_chars),
                             eval_logs_chars="" if ec is None else ec,
                             in_both=str(r.instance_id in other_ids).lower(), notes="; ".join(notes)))
        index.append(dict(dataset=key, file=rel, parquet_file=str(paths[loc[0]].name), file_idx=loc[0],
                          row_group=loc[1], row_in_group=loc[2], row_sha256=h))
    return manifest, index


MANIFEST_COLS = ["dataset", "file", "instance_id", "model", "resolved", "exit_status", "n_trajectory_items",
                 "patch_chars", "eval_logs_chars", "in_both", "notes"]
INDEX_COLS = ["dataset", "file", "parquet_file", "file_idx", "row_group", "row_in_group", "row_sha256"]


def write_csv(path, cols, rows):
    with open(path, "w", encoding="utf-8", newline="") as fh:
        w = csv.DictWriter(fh, fieldnames=cols)
        w.writeheader()
        w.writerows(rows)


# --------------------------------------------------------------------------------------
# Step 4: verification
# --------------------------------------------------------------------------------------
def load_written(out_dir, rel):
    p = Path(out_dir) / rel
    doc = json.loads(p.read_text(encoding="utf-8"))
    side = doc.pop("eval_logs_file", None)
    if side is not None:
        with open(p.parent / side, encoding="utf-8", newline="") as fh:
            doc["eval_logs"] = fh.read()
    return doc


def verify(out_dir, manifest, index, paths_by_key, dfs, ths, args):
    checks = []  # (dataset, check, ok, detail)

    def add(ds, name, ok, detail=""):
        checks.append((ds, name, bool(ok), detail))

    n_s = round(args.n * args.success_frac)
    rng = np.random.default_rng(args.seed + 1)
    for key, cfg in DATASETS.items():
        mrows = [m for m in manifest if m["dataset"] == key]
        irows = {i["file"]: i for i in index if i["dataset"] == key}
        df = dfs[key]
        schema_names = pq.ParquetFile(paths_by_key[key][0]).schema_arrow.names
        parse_ok, label_ok, patch_ok, traj_ok, fields_ok, hash_ok, args_ok = [], [], [], [], [], [], []
        docs = {}
        for m in mrows:
            try:
                d = load_written(out_dir, m["file"])
                docs[m["file"]] = d
                parse_ok.append(True)
            except Exception as e:  # noqa: BLE001
                parse_ok.append(False)
                add(key, "parses", False, f"{m['file']}: {e}")
                continue
            lab = d.get(cfg["success_col"])
            label_ok.append(lab in (True, False, 0, 1) and bool(lab) == (m["resolved"] == "true"))
            patch_ok.append(cfg["patch_col"] in d and (d[cfg["patch_col"]] is None or isinstance(d[cfg["patch_col"]], str)))
            traj = d.get(cfg["traj_col"])
            is_empty_edge = "trajectory=empty" in m["notes"]
            traj_ok.append(isinstance(traj, list) and (len(traj) > 0 or is_empty_edge))
            fields_ok.append(set(d.keys()) == set(schema_names))
            hash_ok.append(row_hash(d) == irows[m["file"]]["row_sha256"])
            if key == "openhands":
                args_ok.append(all(isinstance(tc["function"]["arguments"], str) or tc["function"]["arguments"] is None
                                   for msg in traj for tc in (msg.get("tool_calls") or [])))
        add(key, "every file parses as JSON", all(parse_ok) and len(parse_ok) == len(mrows), f"{sum(parse_ok)}/{len(mrows)}")
        add(key, "success label present and equals manifest", all(label_ok), f"{sum(label_ok)}/{len(label_ok)}")
        add(key, "patch field present", all(patch_ok), f"{sum(patch_ok)}/{len(patch_ok)}")
        add(key, "trajectory non-empty (except labelled empty edge cases)", all(traj_ok), f"{sum(traj_ok)}/{len(traj_ok)}")
        add(key, "saved fields == all source columns", all(fields_ok), f"{sum(fields_ok)}/{len(fields_ok)}")
        add(key, "re-assembled file hash == hash recorded at read time (all files)", all(hash_ok), f"{sum(hash_ok)}/{len(hash_ok)}")
        if key == "openhands":
            add(key, "tool-call `arguments` still raw strings", all(args_ok), f"{sum(args_ok)}/{len(args_ok)}")
        # random re-read of the original rows from the parquet files with a different batch size
        pick = [mrows[i] for i in rng.choice(len(mrows), size=min(args.verify_reread, len(mrows)), replace=False)]
        locs = {m["file"]: (irows[m["file"]]["file_idx"], irows[m["file"]]["row_group"], irows[m["file"]]["row_in_group"]) for m in pick}
        src = fetch_rows(paths_by_key[key], locs.values(), batch_size=3)
        same = [row_hash(src[locs[m["file"]]]) == row_hash(docs[m["file"]]) for m in pick]
        add(key, f"{len(pick)} random rows: source re-read hash == written hash", all(same), f"{sum(same)}/{len(same)}")
        # counts
        res = Counter(m["resolved"] == "true" for m in mrows)
        add(key, f"count == {args.n}", len(mrows) == args.n, str(len(mrows)))
        add(key, f"successful == {n_s}", res[True] == n_s, str(res[True]))
        add(key, f"unsuccessful == {args.n - n_s}", res[False] == args.n - n_s, str(res[False]))
        models = Counter(m["model"] for m in mrows)
        if key == "swe_agent":
            allm = set(df.model.unique())
            add(key, "every model_name represented", set(models) == allm, ", ".join(f"{k}={v}" for k, v in sorted(models.items())))
            for cls in (True, False):
                mm = Counter(m["model"] for m in mrows if (m["resolved"] == "true") == cls)
                avail = set(df.model[df.resolved == cls].unique())
                add(key, f"every model represented among {'successful' if cls else 'unsuccessful'} rows",
                    set(mm) == avail, ", ".join(f"{k}={v}" for k, v in sorted(mm.items())))
        longs = sum("length=long" in m["notes"] for m in mrows)
        edges = sum("bucket=edge" in m["notes"] for m in mrows)
        both = sum(m["in_both"] == "true" for m in mrows)
        add(key, f"long trajectories (~{args.n_long})", abs(longs - args.n_long) <= 1, str(longs))
        add(key, f"edge cases (3-5; asked for {args.n_edge})", 3 <= edges <= 5, str(edges))
        add(key, f"in_both rows <= {args.max_both}", both <= args.max_both, str(both))
        rc = Counter(df.loc[(df.instance_id == m["instance_id"]) & (df.model == m["model"]), "repo_key"].iloc[0] for m in mrows)
        add(key, f"repos with > {args.max_per_repo} rows", max(rc.values()) <= args.max_per_repo,
            f"{sum(v > args.max_per_repo for v in rc.values())} repos over cap; {len(rc)} distinct repos")
    return checks


# --------------------------------------------------------------------------------------
# Docs: README + REPORT sections
# --------------------------------------------------------------------------------------
def write_readme(out_dir, shas, args):
    txt = f"""# Trajectory samples (development fixtures)

Generated by `sample_trajectories.py` on {dt.date.today().isoformat()} (seed {args.seed}).
Rows are copied **exactly as stored** in the source parquet files: no cleaning, normalisation or
reshaping. Only Arrow types were converted to plain JSON types (NaN/inf would become `null`;
{NONFINITE_REPLACED['count']} such values occurred).

## Sources

| key | dataset | URL | revision | license |
|---|---|---|---|---|
| `swe_agent` | nebius/SWE-agent-trajectories | https://huggingface.co/datasets/nebius/SWE-agent-trajectories | `{shas['swe_agent']}` | CC BY 4.0 |
| `openhands` | nebius/SWE-rebench-openhands-trajectories | https://huggingface.co/datasets/nebius/SWE-rebench-openhands-trajectories | `{shas['openhands']}` | CC BY 4.0 |

- **Attribution:** both datasets are by Nebius (CC BY 4.0). Please cite the dataset cards / Nebius blog posts.
- **SWE-agent data:** the dataset card states that if you use the outputs of the models that produced these
  trajectories you must comply with the **Llama 3.1 License** (https://www.llama.com/llama3_1/license/).
  Instances come from nebius/SWE-bench-extra and SWE-bench dev; respect each underlying repository's license
  (listed per instance in nebius/SWE-bench-extra).
- **OpenHands data:** all trajectories were produced by Qwen3-Coder-480B-A35B-Instruct with OpenHands v0.54.0
  (stated on the dataset card; there is no per-row model column, so the manifest `model` value comes from the card).

## Layout

- `swe_agent/<instance_id>__<short-hash>.json` - one full row per file (hash = first 10 hex chars of the SHA-256 of the canonical row JSON).
- `openhands/<instance_id>__<trajectory_id>.json` - one full row per file.
- `manifest.csv` - one line per sample (`resolved` and `in_both` are booleans; `notes` holds bucket / edge-case labels).
- `source_index.csv` - provenance of each row (parquet file, row group, row offset, row SHA-256) used by the verification pass.
- `REPORT.md` - dataset inspection (Step 1), sampling parameters, composition and verification results.

## Things to know

- **Very large `eval_logs`** (SWE-agent; > {args.eval_logs_inline_max:,} chars) are saved in full in a sibling file
  `<name>.eval_logs.txt` (UTF-8, newlines untouched). In the JSON, `eval_logs` is `null` and the extra key
  `eval_logs_file` names that file. This pointer key is the only addition to a row. The verification pass re-assembles
  the original row before hashing.
- **OpenHands tool-call `arguments`** are kept as the raw serialized strings (not deserialised).
- **OpenHands `tools`** (the per-row tool-schema list, ~15k chars) is present in every row; it is not in the card's field table.
- **Field-name difference:** the OpenHands column is `pred_passes_gen_tests` (with an `s`); the card says `pred_passes_gen_test`.
- SWE-agent has no `repo` field; the repo used for variety constraints was derived from `instance_id` and is not stored in rows.
- Trajectory structures differ on purpose: SWE-agent items are `{{cutoff_date, mask, role (system/ai/user), system_prompt, text}}`;
  OpenHands items are chat messages `{{role (system/user/assistant/tool), content, name, tool_call_id, tool_calls}}`.
- `data/samples_tiny/` (committable fixtures) contains {args.tiny_n} short trajectories per dataset copied from this sample.
"""
    (Path(out_dir) / "README.md").write_text(txt, encoding="utf-8")


def sampling_report(R, args, ths, pks, shared, edge_short, dfs, manifest, shas):
    R.add("## Sampling")
    R.add()
    R.add(f"Seed: **{args.seed}**. Parameters: `n={args.n}`, `success_frac={args.success_frac}`, `n_long={args.n_long}`, "
          f"`n_edge={args.n_edge}`, `max_per_repo={args.max_per_repo}`, `max_both={args.max_both}`, `min_items={args.min_items}`, "
          f"`exit_diversity={args.exit_diversity}`, "
          f"quantiles short<={args.short_max_quantile}, long in [{args.long_min_quantile}, {args.long_max_quantile}], "
          f"`eval_logs_inline_max={args.eval_logs_inline_max}`.")
    R.add()
    R.add("Revisions: " + ", ".join(f"{k}=`{v[:10]}`" for k, v in shas.items()) + ".")
    R.add()
    R.add("Method: edge cases first (empty trajectory / empty-or-null patch), then shared instance_ids "
          "(same task in both datasets), then long trajectories, then short-to-medium rows. Every step balances "
          "(success, model), then prefers repos used least so far"
          + (" and exit statuses used least so far (`--exit-diversity`)" if args.exit_diversity else "")
          + ", and keeps rows with overlapping instance_ids out of non-shared slots.")
    R.add()
    rows = []
    for key, cfg in DATASETS.items():
        th = ths[key]
        rows.append([cfg["pretty"], th["short_max"], th["long_min"], th["long_max"]])
    R.add("Length thresholds (n_items of regular rows):")
    R.add()
    R.table(["dataset", "short/medium <=", "long >=", "long <="], rows)
    ids = {k: {m["instance_id"] for m in manifest if m["dataset"] == k and "bucket=shared" in m["notes"]} for k in DATASETS}
    common = ids["swe_agent"] & ids["openhands"]
    R.add(f"Shared-task slots: SWE-agent {len(ids['swe_agent'])}, OpenHands {len(ids['openhands'])}; "
          f"instance_ids present in **both** samples: {len(common)}.")
    if not shared:
        R.add("**There are no instance_ids present in both datasets, so no `in_both=true` rows exist.**")
    R.add()
    for key, cfg in DATASETS.items():
        ms = [m for m in manifest if m["dataset"] == key]
        R.add(f"### {cfg['pretty']} sample composition ({len(ms)} rows)")
        R.add()
        comp = [["resolved / unresolved", f"{sum(m['resolved'] == 'true' for m in ms)} / {sum(m['resolved'] == 'false' for m in ms)}"],
                ["by bucket", ", ".join(f"{k}={v}" for k, v in Counter(re.search(r'bucket=(\w+)', m['notes']).group(1) for m in ms).items())],
                ["by length class", ", ".join(f"{k}={v}" for k, v in Counter(re.search(r'length=(\w+)', m['notes']).group(1) for m in ms).items())],
                ["by model", ", ".join(f"{k}={v}" for k, v in Counter(m['model'] for m in ms).items())],
                ["in_both=true", sum(m['in_both'] == 'true' for m in ms)],
                ["selection relaxations", dict(pks[key].relaxed) or "none"],
                ["edge-case shortfall", edge_short[key]]]
        R.table(["", ""], comp)
        R.add("exit_status in sample: " + ", ".join(f"`{k[:60]}`={v}" for k, v in Counter(m['exit_status'] for m in ms).most_common()))
        R.add()


def verification_report(R, checks):
    R.add("## Verification")
    R.add()
    R.table(["dataset", "check", "result", "detail"], [[d, n, "PASS" if ok else "**FAIL**", det] for d, n, ok, det in checks])
    bad = [c for c in checks if not c[2]]
    R.add(f"**{len(checks) - len(bad)}/{len(checks)} checks passed.**" + ("" if not bad else " Mismatches: " + "; ".join(f"{d}: {n} ({det})" for d, n, _, det in bad)))
    R.add()


def make_tiny(out_dir, tiny_dir, manifest, index, args):
    tiny = Path(tiny_dir)
    if tiny.exists():
        shutil.rmtree(tiny)
    sel_rows = []
    for key, cfg in DATASETS.items():
        (tiny / cfg["subdir"]).mkdir(parents=True, exist_ok=True)
        ms = [m for m in manifest if m["dataset"] == key and "bucket=edge" not in m["notes"] and "length=long" not in m["notes"]]

        def size(m):
            p = Path(out_dir) / m["file"]
            return p.stat().st_size + sum(s.stat().st_size for s in p.parent.glob(p.stem + ".eval_logs.txt"))

        n_s = (args.tiny_n + 1) // 2
        chosen = []
        for cls, k in ((True, n_s), (False, args.tiny_n - n_s)):
            chosen += sorted((m for m in ms if (m["resolved"] == "true") == cls), key=size)[:k]
        for m in chosen:
            p = Path(out_dir) / m["file"]
            shutil.copy2(p, tiny / m["file"])
            for s in p.parent.glob(p.stem + ".eval_logs.txt"):
                shutil.copy2(s, tiny / cfg["subdir"] / s.name)
            sel_rows.append(m)
    write_csv(tiny / "manifest.csv", MANIFEST_COLS, sel_rows)
    return sel_rows


def write_gitignore(root: Path):
    gi = root / ".gitignore"
    want = [".venv/", "__pycache__/", "data/*", "!data/samples_tiny/"]
    have = gi.read_text().splitlines() if gi.exists() else []
    gi.write_text("\n".join(have + [w for w in want if w not in have]) + "\n")


# --------------------------------------------------------------------------------------
def main():
    args = parse_args()
    if sys.version_info < (3, 10):
        sys.exit("Python 3.10+ required")
    out_dir = Path(args.out)
    out_dir.mkdir(parents=True, exist_ok=True)
    tiny_dir = Path(args.tiny_out) if args.tiny_out else out_dir.parent / "samples_tiny"
    revs = {"swe_agent": args.revision_swe_agent, "openhands": args.revision_openhands}

    shas, files, paths, dfs = {}, {}, {}, {}
    for key, cfg in DATASETS.items():
        shas[key], files[key], paths[key] = fetch_files(key, cfg, revs[key], args.cache_dir)
        dfs[key] = get_light(key, cfg, paths[key], shas[key], args)

    R = Report()
    R.add("# REPORT")
    R.add()
    R.add(f"Generated {dt.datetime.now().isoformat(timespec='seconds')} by `sample_trajectories.py`.")
    R.add()
    R.add("# Step 1 - dataset inspection")
    R.add()
    for key, cfg in DATASETS.items():
        inspect_dataset(R, key, cfg, shas[key], files[key], paths[key], dfs[key])
    overlap = report_overlap(R, dfs)
    if args.inspect_only:
        (out_dir / "REPORT.md").write_text(R.text(), encoding="utf-8")
        return

    R.add("# Step 2 - sampling")
    R.add()
    pdfs, ths = {}, {}
    for i, key in enumerate(DATASETS):
        pdfs[key], ths[key] = prepare(dfs[key], overlap, args, np.random.default_rng([args.seed, i]))
    order = shared_order(pdfs, args, np.random.default_rng([args.seed, 99])) if overlap else []
    pks, shared, edge_short, manifest, index = {}, {}, {}, [], []
    for i, (key, cfg) in enumerate(DATASETS.items()):
        pks[key], shared[key], edge_short[key] = select(key, pdfs[key], ths[key], order, args, np.random.default_rng([args.seed, 10 + i]))
        other = set(pdfs["openhands" if key == "swe_agent" else "swe_agent"].instance_id)
        m, ix = write_samples(key, cfg, pdfs[key], pks[key], shared[key], paths[key], out_dir, other, args)
        manifest += m
        index += ix
        log(f"[{key}] wrote {len(m)} samples")
    write_csv(out_dir / "manifest.csv", MANIFEST_COLS, manifest)
    write_csv(out_dir / "source_index.csv", INDEX_COLS, index)
    sampling_report(R, args, ths, pks, order, edge_short, pdfs, manifest, shas)

    checks = verify(out_dir, manifest, index, paths, pdfs, ths, args)
    verification_report(R, checks)
    tiny_rows = make_tiny(out_dir, tiny_dir, manifest, index, args)
    R.add(f"`{tiny_dir}` written with {len(tiny_rows)} short trajectories (committable test fixtures).")
    R.add()
    (out_dir / "REPORT.md").write_text(R.text(), encoding="utf-8")
    write_readme(out_dir, shas, args)
    write_gitignore(Path.cwd())

    print("\n=== SUMMARY ===")
    rows = []
    for key in DATASETS:
        ms = [m for m in manifest if m["dataset"] == key]
        rows.append([key, len(ms), sum(m["resolved"] == "true" for m in ms), sum(m["resolved"] == "false" for m in ms),
                     ", ".join(f"{k.replace('swe-agent-', '')}={v}" for k, v in Counter(m["model"] for m in ms).items()),
                     sum("length=long" in m["notes"] for m in ms), sum("bucket=edge" in m["notes"] for m in ms),
                     sum(m["in_both"] == "true" for m in ms)])
    print(md_table(["dataset", "n", "resolved", "unresolved", "models", "long", "edge", "in_both"], rows))
    bad = [c for c in checks if not c[2]]
    print(f"\nverification: {len(checks) - len(bad)}/{len(checks)} checks passed")
    for d, n, _, det in bad:
        print(f"  MISMATCH [{d}] {n}: {det}")
    sys.exit(1 if bad else 0)


if __name__ == "__main__":
    main()

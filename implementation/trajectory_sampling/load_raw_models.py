#!/usr/bin/env python3
"""
Load every fixture in data/samples_tiny/ into its raw Ecore metamodel (pyecore) and report what does not fit.

    pip install pyecore
    python3 load_raw_models.py [--fixtures data/samples_tiny] [--models ../eclipse/model]

Throwaway check for Phase 1, not the transformation: values are copied 1:1, nothing is parsed.
pyecore enforces attribute types and enum literals on assignment, so a misfit raises instead of passing silently.
"""
from __future__ import annotations

import argparse
import json
import sys
from collections import Counter
from pathlib import Path

from pyecore.resources import ResourceSet, URI


def load_pkg(rs, path):
    pkg = rs.get_resource(URI(str(path))).contents[0]
    rs.metamodel_registry[pkg.nsURI] = pkg
    return pkg


def load_swe_agent(pkg, path, row, problems):
    run = pkg.getEClassifier("SweAgentRun")()
    run.sourceFile = path.name
    top = {"instance_id": "instanceId", "model_name": "modelName", "target": "target", "exit_status": "exitStatus",
           "generated_patch": "generatedPatch", "eval_logs": "evalLogs", "eval_logs_file": "evalLogsFile"}
    for k in row:
        if k not in top and k != "trajectory":
            problems[f"swe_agent row: unmapped JSON key `{k}`"] += 1
    for k, feat in top.items():
        if row.get(k) is not None:
            setattr(run, feat, row[k])
    cls = {"system": "SystemItem", "user": "UserItem", "ai": "AiItem"}
    for i, it in enumerate(row["trajectory"]):
        if it["role"] not in cls:
            problems[f"swe_agent item: role `{it['role']}` has no class"] += 1
            continue
        item = pkg.getEClassifier(cls[it["role"]])()
        item.index = i
        feats = {"mask": "mask", "system_prompt": "systemPrompt", "cutoff_date": "cutoffDate", "text": "text"}
        for k, v in it.items():
            if k == "role":
                continue
            if k not in feats:
                problems[f"swe_agent item: unmapped JSON key `{k}`"] += 1
            elif v is not None:
                if not hasattr(item, feats[k]):
                    problems[f"swe_agent item: `{k}` set on a {it['role']} item, class {cls[it['role']]} lacks it"] += 1
                else:
                    setattr(item, feats[k], v)
        run.trajectory.append(item)
    return run


def load_openhands(pkg, path, row, problems):
    run = pkg.getEClassifier("OpenHandsRun")()
    run.sourceFile = path.name
    top = {"trajectory_id": "trajectoryId", "instance_id": "instanceId", "repo": "repo", "model_patch": "modelPatch",
           "exit_status": "exitStatus", "resolved": "resolved", "gen_tests_correct": "genTestsCorrect",
           "pred_passes_gen_tests": "predPassesGenTests"}
    for k in row:
        if k not in top and k not in ("tools", "trajectory"):
            problems[f"openhands row: unmapped JSON key `{k}`"] += 1
    for k, feat in top.items():
        if row.get(k) is not None:
            setattr(run, feat, row[k])
    for t in row["tools"]:
        spec = pkg.getEClassifier("ToolSpec")()
        spec.type = t.get("type")
        f = t.get("function") or {}
        spec.name = f.get("name")
        spec.description = f.get("description")
        spec.parametersJson = json.dumps(f.get("parameters"))
        run.tools.append(spec)
    role_enum = pkg.getEClassifier("ChatRole")
    for i, m in enumerate(row["trajectory"]):
        msg = pkg.getEClassifier("ChatMessage")()
        msg.index = i
        msg.role = role_enum.getEEnumLiteral(m["role"])
        if msg.role is None:
            problems[f"openhands message: role `{m['role']}` is not a ChatRole literal"] += 1
        for k in m:
            if k not in ("role", "content", "name", "tool_call_id", "tool_calls"):
                problems[f"openhands message: unmapped JSON key `{k}`"] += 1
        msg.content = m.get("content")
        msg.name = m.get("name")
        msg.toolCallId = m.get("tool_call_id")
        for tc in m.get("tool_calls") or []:
            call = pkg.getEClassifier("ToolCall")()
            call.id = tc["id"]
            call.type = tc.get("type")
            call.functionName = tc["function"]["name"]
            call.arguments = tc["function"]["arguments"]
            msg.toolCalls.append(call)
        run.trajectory.append(msg)
    return run


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--fixtures", default="data/samples_tiny")
    ap.add_argument("--models", default="../eclipse/model")
    args = ap.parse_args()
    rs, fx, md = ResourceSet(), Path(args.fixtures), Path(args.models)
    pkgs = {"swe_agent": load_pkg(rs, md / "swe_agent_raw.ecore"), "openhands": load_pkg(rs, md / "openhands_raw.ecore")}
    loaders = {"swe_agent": load_swe_agent, "openhands": load_openhands}
    problems, failed, n = Counter(), 0, 0
    for key in pkgs:
        for path in sorted((fx / key).glob("*.json")):
            n += 1
            row = json.loads(path.read_text(encoding="utf-8"))
            try:
                run = loaders[key](pkgs[key], path, row, problems)
                print(f"OK   {key:9} {path.name[:60]:60} {len(run.trajectory):4} items")
            except Exception as e:  # noqa: BLE001
                failed += 1
                print(f"FAIL {key:9} {path.name[:60]:60} {type(e).__name__}: {e}")
    print(f"\n{n - failed}/{n} fixtures loaded")
    for msg, c in problems.most_common():
        print(f"  misfit x{c}: {msg}")
    sys.exit(1 if failed or problems else 0)


if __name__ == "__main__":
    main()

"""Shared path selection. Held-out runs require the original frozen inputs and code."""
import json
import os
from hashlib import sha256
from pathlib import Path
from xml.etree import ElementTree as ET
import development_set

HERE = Path(__file__).resolve().parent
SPLIT = os.environ.get('TRAJECTORY_STUDY_SPLIT', 'development')
if SPLIT not in ('development','evaluation'):
    raise ValueError('Unknown study split')
DATA = HERE/'dataset'/SPLIT
OUTPUT = HERE.parent/'output/evaluation'/SPLIT
REFS = HERE/'annotations'/('development-v2' if SPLIT=='development' else SPLIT)


def verify():
    dev = development_set.verify()
    if SPLIT == 'development':
        return dev
    lock = json.loads((HERE/'held-out-lock.json').read_text())
    for rel, digest in lock['sha256'].items():
        if sha256((HERE.parent/rel).read_bytes()).hexdigest()!=digest:
            raise ValueError(f'Frozen study file changed: {rel}')
    runs = [r for r in json.loads((HERE/'dataset/manifest.json').read_text()) if r['split']==SPLIT]
    by_id = {r['run_id']:r for r in runs}
    issues = {r['issue'] for r in runs}
    if (len(runs)!=14 or len(by_id)!=14 or len(issues)!=7 or sum(r['actions'] for r in runs)!=503
            or any(sorted(r['agent'] for r in runs if r['issue']==issue)!=['openhands','swe_agent']
                   for issue in issues)):
        raise ValueError('Invalid evaluation cohort')
    trajectories = ET.parse(DATA/'corpus.xmi').findall('trajectories')
    if sorted(t.get('runId') for t in trajectories)!=sorted(by_id):
        raise ValueError('Evaluation corpus mismatch')
    for t in trajectories:
        rid = t.get('runId')
        row = by_id[rid]
        ref = json.loads((REFS/(rid+'.json')).read_text())
        actions = [s for s in t.findall('steps') if s.get('tool') is not None]
        if (row['issue']!=t.get('task') or row['actions']!=len(actions)
                or ref['run_id']!=rid or ref['agent']!=row['agent'] or ref['issue_id']!=row['issue']
                or len(ref['actions'])!=len(actions)):
            raise ValueError(f'Evaluation alignment failed for {rid}')
    return runs


if __name__ == '__main__':
    print(json.dumps(verify()))

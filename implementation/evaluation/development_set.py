"""Verify the development inputs shared by the baseline and all refinements."""
import json
from hashlib import sha256
from pathlib import Path
from xml.etree import ElementTree

HERE = Path(__file__).resolve().parent
DATA = HERE / 'dataset'
REFERENCES = HERE / 'annotations/development-v2'


def verify():
    lock = json.loads((DATA / 'development-lock.json').read_text())
    manifest = json.loads((DATA / 'manifest.json').read_text())
    runs = [row for row in manifest if row['split'] == 'development']
    held_out = [row for row in manifest if row['split'] == 'evaluation']
    if sorted(runs, key=lambda row: row['run_id']) != lock['runs']:
        raise ValueError('Development manifest differs from the baseline')
    for field in ('run_id', 'issue'):
        if {r[field] for r in runs} & {r[field] for r in held_out}:
            raise ValueError(f'Development and evaluation overlap on {field}')
    for relative, expected in lock['sha256'].items():
        if sha256((HERE / relative).read_bytes()).hexdigest() != expected:
            raise ValueError(f'Development input changed: {relative}')
    trajectories = ElementTree.parse(DATA / 'development/corpus.xmi').findall('trajectories')
    expected = {row['run_id']: row for row in runs}
    if sorted(t.get('runId') for t in trajectories) != sorted(expected):
        raise ValueError('Development corpus run IDs differ from the manifest')
    for trajectory in trajectories:
        rid = trajectory.get('runId')
        run = expected[rid]
        ref = json.loads((REFERENCES / (rid + '.json')).read_text())
        count = sum(step.get('tool') is not None for step in trajectory.findall('steps'))
        if (trajectory.get('task') != run['issue'] or count != run['actions']
                or ref['run_id'] != rid or ref['issue_id'] != run['issue']
                or ref['agent'] != run['agent'] or len(ref['actions']) != count):
            raise ValueError(f'Development alignment failed for {rid}')
    return runs


if __name__ == '__main__':
    print(json.dumps(verify()))

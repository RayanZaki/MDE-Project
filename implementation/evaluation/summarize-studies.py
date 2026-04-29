"""Summarize study XMI without consulting annotations or predictions from other runs."""
import json
import xml.etree.ElementTree as ET
from itertools import groupby
from pathlib import Path

from study_split import DATA, OUTPUT as models, verify
verify()
corpus = ET.parse(DATA/'corpus.xmi')
sources = corpus.findall('trajectories')
names = ('base', 'operations', 'phases', 'repairs', 'reads', 'retries')
runs = {name: ET.parse(models / (name + '.xmi')).findall('trajectories') for name in names}
if any(len(items) != len(sources) for items in runs.values()):
    raise ValueError('Trajectory count changed during transformation')


def ids(step):
    return [int(link.get('href').rsplit('.', 1)[1]) + 1 for link in step.findall('matched')]


def fields(step):
    return {f.get('name'): f.get('value') for f in step.findall('fields')}


def explicit_range(action):
    for arg in action.findall('arguments'):
        if arg.get('name') == 'view_range':
            bounds = json.loads(arg.get('value'))
            if (isinstance(bounds, list) and len(bounds) == 2 and
                    all(isinstance(n, int) for n in bounds) and 1 <= bounds[0] <= bounds[1]):
                return bounds
    return None


def summarize(index, source):
    rid = source.get('runId')
    actions = [step for step in source.findall('steps') if step.get('tool') is not None]
    steps = {name: items[index].findall('steps') for name, items in runs.items()}
    for name in ('base', 'operations', 'phases'):
        if len(steps[name]) != len(actions):
            raise ValueError(f'{rid}: unexpected action count in {name}')
    for position, step in enumerate(steps['operations'], 1):
        ref = step.find('matched') if step.get('rule') else step.find('origins')
        if ref.get('href') != f'base.xmi#//@trajectories.{index}/@steps.{position-1}':
            raise ValueError(f'{rid}: operation order changed at {position}')
    blocks = []
    for phase, group in groupby(steps['phases'], key=lambda step: step.get('kind')):
        size = len(list(group))
        blocks.append(phase + (str(size) if size > 1 else ''))

    loops, reads, retries = [], [], []
    for step in steps['repairs']:
        if step.get('kind') != 'FailedLoop':
            continue
        data = fields(step)
        before, after = data.get('beforeFile'), data.get('afterFile')
        label = 'unknown'
        if before and after and 'n/a' not in (before, after):
            if before == after:
                label = 'same_file'
            elif Path(before).is_absolute() and Path(after).is_absolute():
                label = 'different_file'
        loops.append(dict(action_ids=ids(step), comparison=label, **data))

    for step in steps['reads']:
        if step.get('kind') != 'SameFileRead':
            continue
        pair = ids(step)
        left, right = [explicit_range(actions[n - 1]) for n in pair]
        overlap = None
        if left and right:
            overlap = max(0, min(left[1], right[1]) - max(left[0], right[0]) + 1)
        reads.append(dict(action_ids=pair, file=fields(step).get('file'), requested_shared_lines=overlap))

    for step in steps['retries']:
        if step.get('kind') not in ('Recovered', 'StillFailing', 'UnknownRetry'):
            continue
        first, last = ids(step)
        edits = [n for n in range(first + 1, last) if steps['operations'][n - 1].get('kind') == 'EDIT']
        retries.append(dict(checks=[first, last], edit_ids=edits, outcome=step.get('kind')))
    timeline = json.loads((models / f'repairs-{rid}.vir.json').read_text())['views'][0]
    if len(timeline['nodes']) != len(actions) or len(timeline['groups']) != len(loops):
        raise ValueError(f'{rid}: timeline counts differ from XMI')
    return dict(run_id=rid, issue=source.get('task'), actions=len(actions), phase_string=''.join(blocks),
                repairs=loops, same_file_reads=reads, retries=retries)


summary = [summarize(i, source) for i, source in enumerate(sources)]
(models / 'summary.json').write_text(json.dumps(summary, indent=2) + '\n')
for run in summary:
    print(run['issue'], run['run_id'], run['phase_string'], len(run['repairs']),
          'loops,', len(run['same_file_reads']), 'same-file pairs,', len(run['retries']), 'retries')

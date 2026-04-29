"""Isolated CS2 rule checks on small operation models. No study data or scores."""
import sys
from pathlib import Path
import xml.etree.ElementTree as ET

OUT = Path(__file__).resolve().parents[1] / 'output/evaluation/repair-cases'
A, B = '/src/a.py', '/src/b.py'
# name, first edit, target, second edit, result, expected classification
CASES = [
    ('return', A, A, A, 'failed', 'same_file'),
    ('switch', A, A, B, 'failed', 'different_file'),
    ('wrong target', A, B, A, 'failed', None),
    ('success', A, A, A, 'passed', None),
    ('missing outcome', A, A, A, 'unknown', None),
    ('missing target', A, None, A, 'failed', None),
    ('missing first path', None, A, A, 'failed', None),
    ('missing last path', A, A, None, 'failed', 'unknown'),
]


def generate():
    OUT.mkdir(parents=True, exist_ok=True)
    root = ET.Element('b:BehaviorCorpus', {'xmlns:b': 'http://mde-project/behavior/sequence/1.0',
                      'xmlns:xmi': 'http://www.omg.org/XMI', 'xmi:version': '2.0'})
    for _, first, target, last, outcome, _ in CASES:
        run = ET.SubElement(root, 'trajectories')
        for kind, path in [('EDIT', first), ('TEST', target), ('EDIT', last)]:
            step = ET.SubElement(run, 'steps', kind=kind, rule='fixture')
            field = ET.SubElement(step, 'fields', name='file')
            if path:
                field.set('value', path)
            if kind == 'TEST':
                ET.SubElement(step, 'fields', name='outcome', value=outcome)
    ET.indent(root)
    ET.ElementTree(root).write(OUT / 'operations.xmi', encoding='utf-8', xml_declaration=True)


def check():
    runs = ET.parse(OUT / 'repairs.xmi').findall('trajectories')
    for i, (run, case) in enumerate(zip(runs, CASES, strict=True)):
        name, first, target, last, _, expected = case
        loops = run.findall("steps[@kind='FailedLoop']")
        same = run.findall("steps[@kind='SameFileLoop']")
        if len(loops) != int(expected is not None) or len(same) != int(expected == 'same_file'):
            raise ValueError(f'{name}: incorrect loop or equality marker')
        for step in loops + same:
            if [m.get('href') for m in step.findall('matched')] != [
                    f'operations.xmi#//@trajectories.{i}/@steps.{j}' for j in range(3)]:
                raise ValueError(f'{name}: incorrect links')
        if loops:
            fields = {f.get('name'): f.get('value') for f in loops[0].findall('fields')}
            if fields != dict(beforeFile=first, testFile=target, afterFile=last):
                raise ValueError(f'{name}: wrong retained paths')
    print(f'Passed {len(CASES)} isolated CS2 DSL checks')


if __name__ == '__main__':
    {'generate': generate, 'check': check}[sys.argv[1]]()

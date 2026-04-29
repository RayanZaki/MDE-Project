"""Reference annotations for iterative__dvc-3729. Ordinals count actions from one."""
from collections import Counter
from hashlib import sha256
from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET

corpus, folder = map(Path, sys.argv[1:])
if sha256(corpus.read_bytes()).hexdigest() != '7b647f0a3998305d34ac6fed3f8229d35b1afc83640b31a8a30afb71f60ac42a':
    sys.exit("Corpus changed. Review the reference ordinals before rescoring.")

# Defaults: other action, localization. Expectations come from the input commands.
swe = dict(size=19, edit=[1,2,8], read=[7,11,17], test=[], failed=[],
           patch=[1,2,8,13,15], verify=[9,12], general=[19],
           attempts=[], files=[], regions=[], retry=[], backtrack=[])
oh = dict(size=69, edit=[42,48,50,52,67],
          read=[2,4,*range(9,16),*range(17,24),25,26,*range(28,34),35,37,38,40,41,47,65],
          test=[6,43,45,49,51,*range(53,62),63,64,66,68], failed=[43,45,51,55,58,59,61],
          patch=[48], verify=[49,50,51,52,*range(53,62),63,64,66,67,68],
          general=[1,44,46,69], attempts=[42,48,50,52,67],
          files=[17,18,25,29,31,37,40], regions=[18,31,37,40],
          retry=[(43,45)], backtrack=[(51,52)])

models = {p.stem: ET.parse(p).findall('trajectories') for p in [corpus, *folder.glob('*.xmi')]}
scores = {}
for index, ref in [(2, swe), (8, oh)]:
    raw = models['corpus'][index].findall('steps')
    actions = [i for i,x in enumerate(raw) if x.get('tool')]
    assert len(actions) == ref['size']
    print(models['corpus'][index].get('runId'))

    def origins(step):
        result = []
        for link in step.findall('origins'):
            path, fragment = link.get('href').split('#')
            trajectory, pos = map(int, re.fullmatch(r'//@trajectories\.(\d+)/@steps\.(\d+)', fragment).groups())
            assert trajectory == index
            parent = Path(path).stem
            source = models[parent][trajectory].findall('steps')[pos]
            if parent != 'corpus':
                result.extend(origins(source))
            elif pos in actions:
                assert source.find('source').get('file')
                result.append(actions.index(pos) + 1)
        return tuple(result)

    def predicted(model, kind=None):
        for step in models[model][index].findall('steps'):
            if kind is None or step.get('kind') == kind:
                yield origins(step), step.get('kind'), next(
                    (f.get('value') for f in step.findall('fields') if f.get('name') == 'outcome'), None)

    def score(name, expected, actual):
        expected, actual = list(expected), list(actual)
        common = Counter(expected) & Counter(actual)
        totals = scores.setdefault(name, Counter())
        totals.update(tp=sum(common.values()), expected=len(expected), actual=len(actual),
                      exact=int(expected == actual))
        if expected != actual:
            print(name, 'missing', list((Counter(expected)-common).elements()),
                  'extra', list((Counter(actual)-common).elements()))

    def outcome(i):
        return 'failed' if i in ref['failed'] else 'passed'

    for model, labels, default in [('classify', ['EDIT','READ','TEST'], 'Action'),
                                   ('phases', ['Patch','Verify','General'], 'Localize')]:
        expected = []
        for i in range(1, ref['size']+1):
            label = next((k for k in labels if i in ref[k.lower()]), default)
            expected.append(((i,), label, outcome(i) if label == 'TEST' else None))
        actual = [(ids,k,o if k == 'TEST' else None) for ids,k,o in predicted(model)]
        score(model, expected, actual)
        score(model+' coverage', [x[0] for x in expected], [x[0] for x in actual])

    score('attempts', [((i,i+1),outcome(i+1)) for i in ref['attempts']],
          [(ids,o) for ids,k,o in predicted('repair','RepairAttempt')])
    for name, kind in [('files','RepeatedView'), ('regions','RepeatedView'),
                       ('failed','FailedValidation'), ('retry','UnresolvedRetry'),
                       ('backtrack','BacktrackAfterFailure')]:
        spans = ref[name]
        if name in ('files','regions'):
            spans = [(i,i+1) for i in spans]
        if name == 'failed':
            spans = [(i,) for i in spans]
        score(name, spans, [ids for ids,k,o in predicted('detectors',kind)])

    loops = [((50,51,52), '/workspace/iterative__dvc__0.93/test_comprehensive.py', '/workspace/iterative__dvc__0.93/test_comprehensive.py')] if ref is oh else []
    found = []
    for step in models['repair-loops'][index].findall('steps'):
        if step.get('kind') == 'FailedLoop':
            fields = {f.get('name'): f.get('value') for f in step.findall('fields')}
            found.append((origins(step), *(fields[k] for k in ('beforeFile','afterFile'))))
    score('loops', loops, found)
    score('sameFile', [row[0] for row in loops],
          [ids for ids,k,o in predicted('repair-loops','SameFileLoop')])

print('Synthetic failed then passed: expected 0 retries, observed',
      len(models['retry-output'][0].findall("steps[@kind='UnresolvedRetry']")))
for name, counts in scores.items():
    print(name, dict(counts))

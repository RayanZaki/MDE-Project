"""Compare study outputs with provisional v2 references. Run after run-studies.mjs."""
import json
from collections import Counter, defaultdict
from pathlib import Path
from statistics import mean
import xml.etree.ElementTree as ET

import sys
import os
if __name__ == '__main__':
    if sys.argv[1:] not in ([], ['--held-out']):
        raise SystemExit('Expected --held-out or no arguments')
    os.environ['TRAJECTORY_STUDY_SPLIT'] = 'evaluation' if sys.argv[1:] else 'development'
from study_split import verify, DATA, REFS, OUTPUT
from score_reads import compare_reads
from score_retries import compare_retries

def load(path):
    return json.loads(path.read_text())


def metrics(tp, fp, fn):
    return dict(tp=tp, fp=fp, fn=fn,
                precision=tp / (tp + fp) if tp + fp else None,
                recall=tp / (tp + fn) if tp + fn else None,
                f1=2 * tp / (2 * tp + fp + fn) if tp + fp + fn else None)


PARENTS = {'operations': 'base', 'phases': 'operations', 'evidence': 'operations',
           'phases-f2': 'evidence', 'neighbors': 'evidence', 'changes': 'neighbors',
           'history': 'changes', 'phases-f3': 'history'}
VARIANTS = {'F1': 'phases', 'F2': 'phases-f2', 'F3': 'phases-f3'}


def score_run(ref, summary, source, models, index, variant):
    rid = ref['run_id']
    actions = ref['actions']
    unified = source.findall('steps')
    positions = [i for i, step in enumerate(unified) if step.get('tool') is not None]
    size = len(positions)
    if ref['issue_id'] != source.get('task') or len(actions) != size or summary['actions'] != size:
        raise ValueError(f'{rid}: run identity or action count mismatch')
    for name in models:
        if len(models[name]) != size:
            raise ValueError(f'{rid}: unexpected {name} count')
    # Check ordinal alignment through each transformation before comparing labels.
    for i, pos in enumerate(positions):
        record = unified[pos].find('source')
        loc = actions[i]['source']
        if (actions[i]['id'] != i + 1 or int(record.get('itemIndex', '0')) != loc['index']
                or record.get('rawId') != loc['call_id']):
            raise ValueError(f'{rid}: raw source mismatch at action {i+1}')
        for name, parent, slot in [('base', 'corpus', pos)] + [
                (child, parent, i) for child, parent in PARENTS.items()]:
            step = models[name][i]
            link = step.find('matched' if step.get('rule') else 'origins')
            expected = f'{parent}.xmi#//@trajectories.{index}/@steps.{slot}'
            if link is None or link.get('href').split('#')[0].split('/')[-1] != parent + '.xmi' or not link.get('href').endswith(expected):
                raise ValueError(f'{rid}: {name} provenance mismatch at action {i+1}')

    results = {}
    def compare(name, expected, predicted, unknown=()):
        # Exact multiset matching penalizes duplicate predictions and wrong labels.
        ignored = set(unknown)
        truth = Counter(expected)
        guesses = Counter(predicted)
        skipped = sum(n for key, n in guesses.items() if key[0] in ignored)
        guesses = Counter({key: n for key, n in guesses.items() if key[0] not in ignored})
        results[name] = dict(tp=(truth & guesses).total(), fp=(guesses - truth).total(),
                             fn=(truth - guesses).total(), unknown=len(ignored), skipped=skipped,
                             missing=list((truth - guesses).elements()),
                             extra=list((guesses - truth).elements()))

    phases = [(a['phase'], p.get('kind')) for a, p in zip(actions, models[variant])]
    for label in 'LPVG':
        compare('phase_'+label, [(i,) for i,(a,b) in enumerate(phases,1) if a==label],
                [(i,) for i,(a,b) in enumerate(phases,1) if b==label],
                [i for i,(a,b) in enumerate(phases,1) if a=='U'])
    compare('phase', [(i,a) for i,(a,b) in enumerate(phases,1) if a!='U'],
            [(i,b) for i,(a,b) in enumerate(phases,1)],
            [i for i,(a,b) in enumerate(phases,1) if a=='U'])
    if any(b not in list('LPVG') for a,b in phases):
        raise ValueError(f'{rid}: invalid phase in {variant}')
    # A boundary belongs to the first action of the new block. Skip unknown neighbors.
    compare('boundary', [(i,) for i in range(2,size+1) if phases[i-2][0]!=phases[i-1][0]
                         and 'U' not in (phases[i-2][0],phases[i-1][0])],
            [(i,) for i in range(2,size+1) if phases[i-2][1]!=phases[i-1][1]],
            [i for i in range(2,size+1) if 'U' in (phases[i-2][0],phases[i-1][0])])
    if variant != 'phases':
        return dict(run_id=rid, agent=ref['agent'], issue=ref['issue_id'], scores=results,
                    confusion=dict(Counter(a+'->'+b for a,b in phases)))
    compare('check', [(a['id'],a['outcome']) for a in actions if a['operation']=='test' and a['outcome']!='unknown'],
            [(i,{'failed':'failure','passed':'success'}.get(step.find("fields[@name='outcome']").get('value'),'unknown'))
             for i,step in enumerate(models['operations'],1) if step.get('kind')=='TEST'],
            [a['id'] for a in actions if a['operation']=='test' and a['outcome']=='unknown'])
    events = defaultdict(list)
    for event in ref['events']:
        events[event['study']].append(event)
    loops = events[2]
    compare('repair', [(tuple(e['action_ids']),e['label']) for e in loops
                       if e['label'] in ('same_file','different_file')],
            [(tuple(e['action_ids']),e['comparison']) for e in summary['repairs']],
            [tuple(e['action_ids']) for e in loops if e['label'].startswith('unknown')])
    compare('repair_fields', [(tuple(e['action_ids']), *(actions[i-1]['resolved_file'] for i in e['action_ids']))
                              for e in loops if e['label'] in ('same_file','different_file')],
            [(tuple(e['action_ids']),e['beforeFile'],e['testFile'],e['afterFile']) for e in summary['repairs']],
            [tuple(e['action_ids']) for e in loops if e['label'].startswith('unknown')])
    reads = events[3]
    for name, field in [('requested','label'),('displayed','display_label')]:
        compare(name, [(tuple(e['action_ids']),) for e in reads if e[field]=='overlap'],
                [(tuple(e['action_ids']),) for e in summary['same_file_reads']],
                [tuple(e['action_ids']) for e in reads if e[field]=='unknown'])
    eligible = explicit_pairs(reads)
    compare('explicit_subset', [(tuple(e['action_ids']),) for e in reads
                                if e['explicit_ranges'] and e['label']=='overlap'],
            [(tuple(e['action_ids']),) for e in summary['same_file_reads']
             if e['requested_shared_lines'] and tuple(e['action_ids']) in eligible])
    outcomes = {'Recovered':'recovered','StillFailing':'still_failing','UnknownRetry':'unknown'}
    compare('retry', [(e['checks'][0], e['checks'][1], tuple(e['edit_ids']), e['label'])
                      for e in events[4] if e['label'] in ('recovered','still_failing')],
            [(e['checks'][0], e['checks'][1], tuple(e['edit_ids']), outcomes[e['outcome']])
             for e in summary['retries']], [e['checks'][0] for e in events[4] if e['label']=='unknown'])
    return dict(run_id=rid, agent=ref['agent'], issue=ref['issue_id'], scores=results,
                confusion=dict(Counter(a+'->'+b for a,b in phases)))


def explicit_pairs(reads):
    return {tuple(e['action_ids']) for e in reads if e['explicit_ranges'] and e['label']!='unknown'}


def aggregate(rows):
    scores = {}
    for name in rows[0]['scores']:
        counts = [r['scores'][name] for r in rows]
        totals = {k:sum(c[k] for c in counts) for k in ('tp','fp','fn','unknown','skipped')}
        scores[name] = {**metrics(totals['tp'],totals['fp'],totals['fn']), **totals}
    f1 = [scores['phase_'+k]['f1'] for k in 'LPVG']
    return dict(scores=scores, phase_macro_f1=mean(v for v in f1 if v is not None),
                confusion=dict(sum((Counter(r['confusion']) for r in rows), Counter())))


def compare_repairs(sources):
    """Count eligible triples separately from classifying the final edit path."""
    report = {}
    for model, kind in [('repairs-sequence', 'Candidate'), ('repairs-failure', 'Candidate'),
                        ('repairs', 'FailedLoop')]:
        runs = ET.parse(OUTPUT / (model + '.xmi')).findall('trajectories')
        rows = []
        counts = Counter()
        for index, (source, run) in enumerate(zip(sources, runs, strict=True)):
            rid = source.get('runId')
            ref = load(REFS / (rid+'.json'))
            labels = {tuple(e['action_ids']): e['label'] for e in ref['events'] if e['study']==2}
            eligible = {key for key, label in labels.items()
                        if label in ('same_file', 'different_file', 'unknown_path')}
            unknown = set(labels) - eligible - {key for key, label in labels.items() if label=='excluded'}
            prefix = f'operations.xmi#//@trajectories.{index}/@steps.'
            predictions = Counter()
            for step in run.findall(f"steps[@kind='{kind}']"):
                links = [m.get('href') for m in step.findall('matched')]
                if len(links)!=3 or not all(link.startswith(prefix) for link in links):
                    raise ValueError(f'{rid}: invalid {model} match links')
                ids = tuple(int(link[len(prefix):])+1 for link in links)
                if ids != tuple(range(ids[0], ids[0]+3)) or not 1 <= ids[0] <= len(ref['actions'])-2:
                    raise ValueError(f'{rid}: nonadjacent or out-of-range {model} match')
                predictions[ids] += 1
            known = Counter({key:n for key,n in predictions.items() if key not in unknown})
            truth = Counter(eligible)
            counts.update(tp=(truth & known).total(), fp=(known-truth).total(),
                          fn=(truth-known).total(), unknown=len(unknown),
                          skipped=predictions.total()-known.total())
            rows.append(dict(run_id=rid, predicted=sorted(predictions.elements()),
                             extra=sorted((known-truth).elements()), missed=sorted((truth-known).elements())))
        result = metrics(counts['tp'], counts['fp'], counts['fn'])
        report[model] = dict(**result, unknown=counts['unknown'], skipped=counts['skipped'], runs=rows)
        print(model, 'eligibility', result)
    (OUTPUT/'repair-comparison.json').write_text(json.dumps(report,indent=2)+'\n')


def main():
    verify()
    sources = ET.parse(DATA / 'corpus.xmi').findall('trajectories')
    summary = load(OUTPUT / 'summary.json')
    models = {name:ET.parse(OUTPUT / (name+'.xmi')).findall('trajectories')
              for name in ('base', *PARENTS)}
    if any(len(model) != len(sources) for model in models.values()):
        raise ValueError('Unexpected trajectory count')
    baseline = []
    variants = {name: [] for name in VARIANTS}
    for i,(source, run) in enumerate(zip(sources,summary,strict=True)):
        rid = source.get('runId')
        ref = load(REFS / (rid+'.json'))
        if rid != run['run_id'] or rid != ref['run_id']:
            raise ValueError('Run order mismatch')
        steps = {name:model[i].findall('steps') for name,model in models.items()}
        for name, model in VARIANTS.items():
            row = score_run(ref,run,source,steps,i,model)
            if name == 'F1':
                baseline.append({**row, 'scores': {k:v for k,v in row['scores'].items() if k!='boundary'}})
            row['scores'] = {k:v for k,v in row['scores'].items()
                             if k.startswith('phase') or k=='boundary'}
            row['sequence'] = ''.join(step.get('kind') for step in steps[model])
            variants[name].append(row)
    compare_repairs(sources)
    compare_reads(OUTPUT, REFS, sources, summary, metrics)
    compare_retries(OUTPUT, REFS, sources, metrics)
    report = {}
    for name, records in variants.items():
        by_agent = {agent:aggregate([r for r in records if r['agent']==agent])
                    for agent in sorted({r['agent'] for r in records})}
        total = aggregate(records)
        report[name] = dict(all=total, agents=by_agent, runs=records)
        print(name, 'correct', total['scores']['phase']['tp'], 'macro-F1',
              round(total['phase_macro_f1'],3), 'boundary F1', round(total['scores']['boundary']['f1'],3))
    (OUTPUT/'phase-comparison.json').write_text(json.dumps(report,indent=2)+'\n')
    rows = baseline
    groups = {'all':aggregate(rows)}
    for agent in sorted({r['agent'] for r in rows}):
        groups[agent] = aggregate([r for r in rows if r['agent']==agent])
    (OUTPUT/'scores.json').write_text(json.dumps(dict(groups=groups,runs=rows),indent=2)+'\n')
    for group, result in groups.items():
        print(group, 'phase macro-F1', round(result['phase_macro_f1'],3))
        for name,m in result['scores'].items():
            values = ['—' if m[k] is None else f'{m[k]:.3f}' for k in ('precision','recall','f1')]
            print(f"{name:18} TP {m['tp']:3} FP {m['fp']:3} FN {m['fn']:3}  P/R/F1", *values)


if __name__ == '__main__':
    main()

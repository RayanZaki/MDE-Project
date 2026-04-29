"""Score check outcomes and exact CS4 retry events on verified development inputs."""
import json
import xml.etree.ElementTree as ET
from collections import Counter

LABELS = {'Recovered':'recovered', 'StillFailing':'still_failing', 'UnknownRetry':'unknown'}
OUTCOMES = {'failed':'failure', 'passed':'success', 'unknown':'unknown'}


def fields(step):
    return {f.get('name'):f.get('value') for f in step.findall('fields')}


def compare_retries(output, references, sources, metrics):
    report = {}
    def model(name):
        return ET.parse(output/(name+'.xmi')).findall('trajectories')
    original = model('operations')
    for variant, parent, name, previous in [('F1','operations','retries','base'),
                                             ('F2','tracebacks','retries-f2','operations'),
                                             ('F3','completions','retries-f3','tracebacks')]:
        totals = {}
        chart, expected_chart = Counter(), Counter()
        matrix = {label:{'with_edit':0,'without_edit':0} for label in ('recovered','still_failing')}
        records = []
        for i,(source,base,stream,result) in enumerate(zip(sources,original,model(parent),model(name),strict=True)):
            rid = source.get('runId')
            ref = json.loads((references/(rid+'.json')).read_text())
            events = [e for e in ref['events'] if e['study']==4]
            tests = [a for a in ref['actions'] if a['operation']=='test']
            steps = stream.findall('steps')
            checks, retries, retained, predictions = [], [], [], []
            errors = {}
            for j,(a,b) in enumerate(zip(base.findall('steps'),steps,strict=True)):
                link = b.find('matched' if b.get('rule') else 'origins')
                if (link is None or link.get('href') != f'{previous}.xmi#//@trajectories.{i}/@steps.{j}'
                        or a.get('kind')!=b.get('kind')):
                    raise ValueError(f'{rid}: {parent} alignment error at {j+1}')
                if b.get('kind')=='TEST':
                    old, new = fields(a),fields(b)
                    if old['outcome']!='unknown' and old['outcome']!=new['outcome']:
                        raise ValueError(f'{rid}: recorded outcome overwritten')
                    checks.append((j+1,OUTCOMES[new['outcome']]))
            agent = ref['agent'].upper()
            for step in result.findall('steps'):
                kind = step.get('kind')
                if kind not in LABELS:
                    continue
                links = [m.get('href') for m in step.findall('matched')]
                prefix = f'{parent}.xmi#//@trajectories.{i}/@steps.'
                if len(links)!=2 or not all(link.startswith(prefix) for link in links):
                    raise ValueError(f'{rid}: incorrect retry references')
                first,last = [int(link[len(prefix):])+1 for link in links]
                if not 1 <= first < last <= len(steps):
                    raise ValueError(f'{rid}: invalid check pair')
                edits = tuple(n for n in range(first+1,last) if steps[n-1].get('kind')=='EDIT')
                paths = tuple(fields(steps[n-1]).get('file') for n in edits)
                data = fields(step)
                outcomes = tuple(OUTCOMES[data[k]] for k in ('firstOutcome','secondOutcome'))
                event = (first,last,edits,LABELS[kind])
                retries.append(event)
                retained.append((*event,paths,outcomes,data['command'].strip()))
                chart[agent,kind]+=1
                if kind != 'UnknownRetry':
                    matrix[LABELS[kind]]['with_edit' if edits else 'without_edit']+=1
                predictions.append(dict(checks=[first,last], edit_ids=edits, edit_paths=paths,
                                        label=LABELS[kind], outcomes=outcomes, command=data['command']))
            def compare(key, actual, predicted, ignored=()):
                truth = Counter(actual)
                guesses = Counter(p for p in predicted if p[0] not in ignored)
                totals.setdefault(key,Counter()).update(tp=(truth & guesses).total(),
                    fp=(guesses-truth).total(), fn=(truth-guesses).total(), unknown=len(ignored),
                    skipped=len(predicted)-guesses.total())
                errors[key] = dict(missing=list((truth-guesses).elements()),extra=list((guesses-truth).elements()))
            compare('check',[(a['id'],a['outcome']) for a in tests if a['outcome']!='unknown'],checks,
                    {a['id'] for a in tests if a['outcome']=='unknown'})
            expected, details = [], []
            for e in events:
                if e['label'] not in matrix:
                    continue
                key = (*e['checks'],tuple(e['edit_ids']),e['label'])
                expected.append(key)
                command = ref['actions'][key[0]-1]['command'].strip()
                details.append((*key,tuple(e['edit_paths']),tuple(e['outcomes']),command))
                expected_chart[agent, 'Recovered' if e['label']=='recovered' else 'StillFailing'] += 1
            unknown = {e['checks'][0] for e in events if e['label']=='unknown'}
            compare('retry',expected,retries,unknown)
            compare('retained',details,retained,unknown)
            records.append(dict(run_id=rid,retries=predictions,errors=errors,
                                unknown_checks=[j for j,outcome in checks if outcome=='unknown']))
        rows = json.loads((output/(name+'.vir.json')).read_text())['views'][0]['rows']
        shown = Counter()
        for row in rows:
            shown[row['group'],row['category']] += row['value']
        if shown!=chart:
            raise ValueError(f'{variant}: chart differs from retry model')
        scores = {key:{**metrics(c['tp'],c['fp'],c['fn']),**c} for key,c in totals.items()}
        report[variant] = dict(scores=scores, combinations=matrix, runs=records,
            chart=[dict(agent=a,category=k,actual=shown[a,k],reference=expected_chart[a,k])
                   for a,k in sorted(set(shown)|set(expected_chart))])
        print(variant, 'CS4', {k:(v['tp'],v['fp'],v['fn']) for k,v in scores.items()}, matrix)
    (output/'retry-comparison.json').write_text(json.dumps(report,indent=2)+'\n')

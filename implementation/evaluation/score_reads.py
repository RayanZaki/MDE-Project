"""Compare CS3 predictions by run and ordered action IDs, keeping both criteria separate."""
import json
from collections import Counter
import xml.etree.ElementTree as ET


def compare_reads(output, references, sources, summary, metrics):
    models = [ET.parse(output/(name+'.xmi')).findall('trajectories')
              for name in ('ranges','overlaps')]
    rows = []
    totals = {}
    for i,(source,run,pairs,markers) in enumerate(zip(sources,summary,*models,strict=True)):
        rid = source.get('runId')
        events = json.loads((references/(rid+'.json')).read_text())['events']
        truth = {tuple(e['action_ids']):e for e in events if e['study']==3}
        guesses = {'SameFileRead':[tuple(p['action_ids']) for p in run['same_file_reads']],
                   'ExplicitOverlap':[], 'RequestedOverlap':[], 'DisplayedOverlap':[], 'FailedRequest':[]}
        counts = {'RequestedOverlap':[], 'DisplayedOverlap':[]}
        records = []
        for pair in pairs.findall('steps'):
            data = {f.get('name'): f.get('value') for f in pair.findall('fields')}
            records.append((int(data['firstId']),int(data['secondId'])))
        for step in markers.findall('steps'):
            kind = step.get('kind')
            if kind == 'RangePair':
                continue
            links = step.findall('matched')
            prefix = f'ranges.xmi#//@trajectories.{i}/@steps.'
            if len(links)!=1 or not links[0].get('href').startswith(prefix):
                raise ValueError(f'{rid}: invalid range marker link')
            idx = int(links[0].get('href')[len(prefix):])
            if not 0 <= idx < len(records):
                raise ValueError(f'{rid}: invalid pair index')
            key = records[idx]
            guesses[kind].append(key)
            if kind in counts:
                counts[kind].append((*key,int(step.find("fields[@name='shared']").get('value'))))
        results = {}
        def compare(name, expected, predictions, unknown=()):
            ref = Counter(expected)
            pred = Counter(p for p in predictions if p[:2] not in unknown)
            totals.setdefault(name,Counter()).update(tp=(ref & pred).total(), fp=(pred-ref).total(),
                fn=(ref-pred).total(), unknown=len(unknown), skipped=len(predictions)-pred.total())
            results[name] = dict(extra=sorted((pred-ref).elements()), missing=sorted((ref-pred).elements()))
        compare('pairs',list(truth),records)
        for target,field,lines,marker in [('requested','label','shared_lines','RequestedOverlap'),
                                         ('displayed','display_label','displayed_shared_lines','DisplayedOverlap')]:
            known = [key for key,e in truth.items() if e[field]=='overlap']
            unknown = {key for key,e in truth.items() if e[field]=='unknown'}
            for variant in ('SameFileRead','ExplicitOverlap',marker):
                compare(target+'_'+variant,known,guesses[variant],unknown)
            compare(target+'_exact_count',[(*key,truth[key][lines]) for key in known],counts[marker],unknown)
        compare('failed_request',[key for key,e in truth.items() if e['display_label']=='failed_request'],
                guesses['FailedRequest'],{key for key,e in truth.items() if e['display_label']=='unknown'})
        rows.append(dict(run_id=rid,predictions=guesses,shared_lines=counts,errors=results))
    scores = {}
    for name,c in totals.items():
        scores[name] = {**metrics(c['tp'],c['fp'],c['fn']),**c}
        print(name,dict(c))
    (output/'read-comparison.json').write_text(json.dumps(dict(scores=scores,runs=rows),indent=2)+'\n')

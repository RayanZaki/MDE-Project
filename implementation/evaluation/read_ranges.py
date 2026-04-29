"""Attach inclusive line counts to DSL read pairs without using reference labels."""
import json
import re
import xml.etree.ElementTree as ET
from pathlib import Path

from study_split import verify, DATA, OUTPUT as OUT



def read_evidence(action, response):
    if response.startswith("Here's the files and directories"):
        return None
    path = action.get('targetPath')
    header = re.match(r'^\[File: (.+?) \(\d+ lines? total\)\]', response)
    if header:
        path = header[1]
    if path in ('n/a', ''):
        path = None
    failed = bool(re.match(r'ERROR:|File .+ not found', response))
    bounds = None
    for arg in action.findall('arguments'):
        if arg.get('name') == 'view_range':
            value = json.loads(arg.get('value') or 'null')
            if (isinstance(value, list) and len(value) == 2 and
                    all(type(n) is int for n in value) and value[0] > 0 and
                    (value[1] == -1 or value[1] >= value[0])):
                bounds = tuple(value)
    shown = None
    if not failed and '<NOTE>' not in response and '<response clipped>' not in response:
        pattern = r'^(\d+):' if header else r'^ *(\d+)\t'
        lines = [int(n) for n in re.findall(pattern, response, re.M)]
        if lines and lines[0] > 0 and all(b == a+1 for a,b in zip(lines, lines[1:])):
            shown = (lines[0], lines[-1])
    explicit = bool(bounds and bounds[1] != -1)
    if bounds and bounds[1] == -1:
        bounds = shown if shown and bounds[0] == shown[0] else None
    elif bounds is None and (header or response.startswith("Here's the result of running `cat -n`")):
        bounds = shown
    return dict(path=path, explicit=explicit, requested=bounds, displayed=shown, failed=failed)


def shared(a, b, key):
    if not a['path'] or not b['path']:
        return None
    if a['path'] != b['path']:
        return 0
    x, y = a[key], b[key]
    if not x or not y:
        return None
    return max(0, min(x[1],y[1]) - max(x[0],y[0]) + 1)


def generate():
    verify()
    sources = ET.parse(DATA/'corpus.xmi').findall('trajectories')
    model = ET.parse(OUT/'reads.xmi')
    ET.register_namespace('behaviorSequence', model.getroot().tag[1:].split('}')[0])
    ET.register_namespace('xmi', 'http://www.omg.org/XMI')
    for i, (run, source) in enumerate(zip(model.findall('trajectories'), sources, strict=True)):
        raw = source.findall('steps')
        actions = [s for s in raw if s.get('tool') is not None]
        def evidence(j):
            action = actions[j]
            link = action.get('observation')
            if link and not link.startswith(f'//@trajectories.{i}/@steps.'):
                raise ValueError('Cross-run observation')
            text = raw[int(link.rsplit('.',1)[1])].get('content','') if link else ''
            return read_evidence(action, text)
        parent = f'reads.xmi#//@trajectories.{i}'
        run.find('origin').set('href', parent)
        for j, step in enumerate(run.findall('steps')):
            run.remove(step)
            if step.get('kind') != 'ReadPair':
                continue
            links = [m.get('href') for m in step.findall('matched')]
            prefix = f'operations.xmi#//@trajectories.{i}/@steps.'
            if len(links)!=2 or not all(link.startswith(prefix) for link in links):
                raise ValueError('Invalid read pair references')
            x,y = [int(link.rsplit('.',1)[1]) for link in links]
            if not 0 <= x < y < len(actions) or y != x+1:
                raise ValueError('Invalid read pair positions')
            a,b = evidence(x),evidence(y)
            if not a or not b:
                continue
            failed = a['failed'] or b['failed']
            pair = ET.SubElement(run,'steps',kind='RangePair',rule='intervals')
            data = dict(firstId=x+1,secondId=y+1,explicit=int(a['explicit'] and b['explicit']),
                        requested=shared(a,b,'requested'), failed=int(failed),
                        displayed=None if failed else shared(a,b,'displayed'))
            for name,value in data.items():
                field = ET.SubElement(pair,'fields',name=name)
                if value is not None:
                    field.set('value',str(value))
            for tag in ('origins','matched'):
                ET.SubElement(pair,tag,href=f'{parent}/@steps.{j}')
    ET.indent(model)
    model.write(OUT/'ranges.xmi',encoding='utf-8',xml_declaration=True)


if __name__ == '__main__':
    generate()

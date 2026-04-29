"""Expose adjacent evidence and prefix membership without assigning phase labels."""
import sys
from pathlib import Path
import xml.etree.ElementTree as ET

from study_split import verify, DATA, OUTPUT as OUT



def enrich(mode):
    verify()
    parent = {'neighbors': 'evidence', 'history': 'changes'}[mode]
    model = ET.parse(OUT / (parent + '.xmi'))
    ET.register_namespace('behaviorSequence', model.getroot().tag[1:].split('}')[0])
    ET.register_namespace('xmi', 'http://www.omg.org/XMI')
    sources = ET.parse(DATA/'corpus.xmi').findall('trajectories')
    for i, (run, source) in enumerate(zip(model.findall('trajectories'), sources, strict=True)):
        prefix = f'{parent}.xmi#//@trajectories.{i}'
        run.find('origin').set('href', prefix)
        steps = run.findall('steps')
        raw = source.findall('steps')
        actions = [a for a in raw if a.get('tool') is not None]
        seen = set()
        for j, (step, action) in enumerate(zip(steps, actions, strict=True)):
            if mode == 'neighbors':
                link = action.get('observation')
                response = ''
                if link and step.get('kind') == 'EDIT':
                    if not link.startswith(f'//@trajectories.{i}/@steps.'):
                        raise ValueError(f'Unexpected observation reference {link}')
                    response = raw[int(link.rsplit('.', 1)[1])].get('content') or ''
                fields = {'previousKind': steps[j-1].get('kind') if j else 'START',
                          'response': response}
            else:
                fields = {'seenChanged': 'yes' if 'Changed' in seen else 'no'}
                seen.add(step.get('kind'))
            step.attrib.pop('rule', None)
            for child in list(step):
                if child.tag != 'fields':
                    step.remove(child)
            for name, value in fields.items():
                ET.SubElement(step, 'fields', name=name, value=value)
            ET.SubElement(step, 'origins', href=f'{prefix}/@steps.{j}')
    ET.indent(model)
    model.write(OUT / (mode + '.xmi'), encoding='utf-8', xml_declaration=True)


if __name__ == '__main__':
    enrich(sys.argv[1])

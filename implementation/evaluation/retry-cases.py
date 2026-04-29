"""Isolated operation sequences for CS4. Excluded from all empirical scores."""
from pathlib import Path
import sys
import xml.etree.ElementTree as ET

OUT = Path(__file__).resolve().parents[1]/'output/evaluation/retry-cases'
TRACE = 'Traceback (most recent call last):\n  File "a.py", line 1\nValueError: invalid input'
SUCCESS = 'Script completed successfully, no errors.'
# Original outcome, linked text, expected outcome, command
FAIL = ('failed', SUCCESS, 'failed', 'pytest')
PASS = ('passed', TRACE, 'passed', 'pytest')
ERROR = ('unknown', TRACE, 'failed', 'pytest')
OK = ('unknown', SUCCESS, 'passed', 'pytest')
UNCLEAR = ('unknown', 'running checks...', 'unknown', 'pytest')
CASES = [
    ('recovery without edit', [ERROR, OK], ['Recovered']),
    ('failure after edit', [FAIL, 'EDIT', ERROR], ['StillFailing']),
    ('recorded outcomes prevail', [FAIL, 'READ', 'SETUP', PASS], ['Recovered']),
    ('ambiguous retry', [FAIL, UNCLEAR], ['UnknownRetry']),
    ('unconfirmed first failure', [UNCLEAR, PASS], []),
    ('different command', [FAIL, (*PASS[:3], 'pytest other.py'), PASS], []),
    ('interruption', [FAIL, 'OTHER', PASS], []),
    ('overlapping attempts', [FAIL, ERROR, OK], ['StillFailing','Recovered']),
]


def generate():
    OUT.mkdir(parents=True,exist_ok=True)
    root = ET.Element('b:BehaviorCorpus', {'xmlns:b':'http://mde-project/behavior/sequence/1.0',
                      'xmlns:xmi':'http://www.omg.org/XMI','xmi:version':'2.0'})
    for _, events, _ in CASES:
        run = ET.SubElement(root,'trajectories')
        for event in events:
            if isinstance(event,str):
                ET.SubElement(run,'steps',kind=event,rule='fixture')
                continue
            outcome,text,_,cmd = event
            step = ET.SubElement(run,'steps',kind='TEST',rule='fixture')
            for key,value in dict(outcome=outcome,checkOutput=text,command=cmd).items():
                ET.SubElement(step,'fields',name=key,value=value)
    ET.ElementTree(root).write(OUT/'operations.xmi',encoding='utf-8',xml_declaration=True)


def check():
    streams = ET.parse(OUT/'completions.xmi').findall('trajectories')
    runs = ET.parse(OUT/'retries.xmi').findall('trajectories')
    for (name,events,labels),stream,run in zip(CASES,streams,runs,strict=True):
        for event,step in zip(events,stream.findall('steps'),strict=True):
            if not isinstance(event,str) and step.find("fields[@name='outcome']").get('value')!=event[2]:
                raise ValueError(name + ': incorrect outcome')
        if [s.get('kind') for s in run.findall("steps[@rule='repeatedCheck']")] != labels:
            raise ValueError(name + ': incorrect retry')
    print(f'Passed {len(CASES)} isolated CS4 DSL checks')


if __name__ == '__main__':
    {'generate':generate,'check':check}[sys.argv[1]]()

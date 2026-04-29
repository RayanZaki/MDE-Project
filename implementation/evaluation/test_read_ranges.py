"""Small checks for CS3 interval handling, independent of trajectory annotations."""
import unittest
import xml.etree.ElementTree as ET

from read_ranges import read_evidence, shared


def view(bounds, result):
    action = ET.Element('steps',targetPath='/src/a.py')
    ET.SubElement(action,'arguments',name='view_range',value=bounds)
    return read_evidence(action,result)


class RangeTests(unittest.TestCase):
    def test_endpoint(self):
        first = view('[10,30]', '')
        self.assertEqual(shared(first,view('[30,50]', ''),'requested'),1)
        self.assertEqual(shared(first,view('[31,50]', ''),'requested'),0)

    def test_rejected(self):
        response = view('[1,3]', 'ERROR: invalid range\n 1\ttext')
        self.assertTrue(response['failed'])
        self.assertIsNone(response['displayed'])
        self.assertEqual(response['requested'],(1,3))

    def test_partial(self):
        for text in (' 1\ta\n 3\tc', ' 1\ta\n<NOTE>clipped</NOTE>'):
            self.assertIsNone(view('[1,-1]', text)['requested'])

    def test_open_ended(self):
        result = view('[9,-1]', ' 9\ta\n10\tb')
        self.assertEqual(result['requested'],(9,10))
        self.assertFalse(result['explicit'])

    def test_navigation(self):
        result = read_evidence(ET.Element('steps'), '[File: /src/a.py (20 lines total)]\n9:a\n10:b')
        self.assertEqual(result['path'],'/src/a.py')
        self.assertEqual(result['displayed'],(9,10))
        self.assertEqual(shared(result,view('[9,10]', ''),'requested'),2)
        self.assertEqual(shared(result,dict(result,path='/src/b.py'),'displayed'),0)

    def test_directory(self):
        self.assertIsNone(view('null', "Here's the files and directories up to 2 levels deep"))


if __name__ == '__main__':
    unittest.main()

import json
import unittest
import jsonschema
from catalogue import compile_catalogue, HERE

class CatalogueTest(unittest.TestCase):
    def setUp(self):
        self.baseline = json.loads((HERE / 'baseline.json').read_text())
        self.data = json.loads((HERE / 'catalogue.json').read_text())

    def test_recipes(self):
        self.assertIn('ShelfBanner', compile_catalogue(self.data, self.baseline))

    def test_duplicate_missing_pattern_unsupported_and_overflow(self):
        original = self.data['entries'][0]
        for entry in (original, dict(original, id='other', title='Other', pattern='missing'),
                      dict(original, kind='quick'), dict(original, id='../path')):
            with self.assertRaises((ValueError, jsonschema.ValidationError)):
                compile_catalogue(dict(version=1, entries=[original,entry]),self.baseline)
        with self.assertRaises(ValueError):
            compile_catalogue(dict(version=1,entries=[
                dict(original,id=f'style-{i}',title=f'Style {i}') for i in range(38)
            ]),self.baseline)

    def test_generated_section_art_reserves_its_slots(self):
        section = self.data['entries'][0]
        inventory = json.loads((HERE.parent / 'custom-07/activation-inventory.json').read_text())
        duplicate = inventory['section']['activate'][0]
        with self.assertRaisesRegex(ValueError, 'identifier'):
            compile_catalogue(dict(version=1, entries=[dict(section, id=duplicate)]), self.baseline)
        with self.assertRaisesRegex(ValueError, 'limit exceeded'):
            compile_catalogue(dict(version=1, entries=self.data['entries'] + [
                dict(section, id='extra', title='Extra')
            ]), self.baseline)

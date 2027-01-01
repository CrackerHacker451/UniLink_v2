"""Check source policy before downloading Android build dependencies."""
from pathlib import Path
from xml.etree import ElementTree
import unittest

MAIN = Path(__file__).resolve().parents[1] / 'app/src/main'
ANDROID = '{http://schemas.android.com/apk/res/android}'
APP = ElementTree.parse(MAIN / 'AndroidManifest.xml').find('application')


class AndroidPolicy(unittest.TestCase):
    def test_debug_mode_comes_from_build_type(self):
        self.assertIsNone(APP.get(ANDROID + 'debuggable'))

    def test_night_colors_have_defaults(self):
        def colors(folder):
            return {node.get('name') for path in (MAIN / 'res' / folder).glob('*.xml')
                    for node in ElementTree.parse(path).findall('color')}
        self.assertFalse(colors('values-night') - colors('values'))

    def test_private_state_stays_local(self):
        self.assertEqual(APP.get(ANDROID + 'allowBackup'), 'false')
        for key, name, sections in [
            ('fullBackupContent', 'backup_rules', ['.']),
            ('dataExtractionRules', 'data_extraction_rules', ['cloud-backup', 'device-transfer'])
        ]:
            self.assertEqual(APP.get(ANDROID + key), '@xml/' + name)
            xml = ElementTree.parse(MAIN / 'res/xml' / (name + '.xml'))
            for section in sections:
                domains = {e.get('domain') for e in xml.findall(section + '/exclude') if e.get('path') == '.'}
                self.assertEqual(domains, {'root', 'file', 'database', 'sharedpref', 'external',
                                           'device_root', 'device_file', 'device_database', 'device_sharedpref'})

    def test_transport_and_data_minimisation(self):
        self.assertEqual(APP.get(ANDROID + 'usesCleartextTraffic'), 'false')
        metadata = {m.get(ANDROID + 'name'): m.get(ANDROID + 'value') for m in APP.findall('meta-data')}
        for key in ('firebase_analytics_collection_enabled', 'firebase_crashlytics_collection_enabled'):
            self.assertEqual(metadata.get(key), 'false')
        manifest = ElementTree.parse(MAIN / 'AndroidManifest.xml')
        permissions = {p.get(ANDROID + 'name').split('.')[-1] for p in manifest.findall('uses-permission')}
        self.assertFalse(permissions & {'ACCESS_FINE_LOCATION', 'ACCESS_COARSE_LOCATION',
                                      'READ_EXTERNAL_STORAGE', 'READ_MEDIA_AUDIO',
                                      'READ_MEDIA_IMAGES', 'READ_MEDIA_VIDEO'})

    def test_internal_hubs_are_private(self):
        activities = {a.get(ANDROID + 'name'): a for a in APP.findall('activity')}
        for name in ('HackathonsHubActivity', 'TeamSquadsHubActivity'):
            self.assertEqual(activities['.activities.' + name].get(ANDROID + 'exported'), 'false')


if __name__ == '__main__':
    unittest.main()

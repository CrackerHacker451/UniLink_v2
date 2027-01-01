"""Check source policy before downloading Android build dependencies."""
from pathlib import Path
from xml.etree import ElementTree
import unittest
from datetime import datetime
import json
from urllib.parse import urlsplit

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

    def test_file_provider_limits_camera_sharing(self):
        paths = ElementTree.parse(MAIN / 'res/xml/file_paths.xml')
        self.assertEqual({(e.tag, e.get('path')) for e in paths.getroot()},
                         {('cache-path', 'camera_photos/'), ('cache-path', 'edited_photos/')})

    def test_curated_hackathons(self):
        raw = (MAIN / 'assets/hackathons.json').read_bytes()
        self.assertLessEqual(len(raw), 1024 * 1024)
        rows = json.loads(raw)
        self.assertIsInstance(rows, list)
        self.assertLessEqual(len(rows), 1000)
        seen = set()
        for row in rows:
            with self.subTest(name=row['name']):
                def time(key):
                    return datetime.strptime(row[key], '%Y-%m-%dT%H:%M:%SZ')
                self.assertLess(time('start'), time('end'))
                self.assertLess(time('createdAt'), time('end'))
                if 'closes' in row:
                    self.assertLessEqual(time('closes'), time('end'))
                url = urlsplit(row['website'])
                self.assertEqual(url.scheme, 'https')
                self.assertEqual(url.netloc, url.hostname)
                self.assertTrue(url.hostname.endswith('.devfolio.co'))
                self.assertTrue(0 < len(row['name'].strip()) <= 140)
                key = (row['name'].strip().lower(), row['start'])
                self.assertNotIn(key, seen)
                seen.add(key)

    def test_internal_hubs_are_private(self):
        activities = {a.get(ANDROID + 'name'): a for a in APP.findall('activity')}
        for name in ('HackathonsHubActivity', 'TeamSquadsHubActivity'):
            self.assertEqual(activities['.activities.' + name].get(ANDROID + 'exported'), 'false')


if __name__ == '__main__':
    unittest.main()

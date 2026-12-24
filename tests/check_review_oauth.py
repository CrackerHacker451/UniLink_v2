"""Check apksigner output against the Android clients in the Firebase export."""
import json
import re
import sys
from pathlib import Path

app = Path(__file__).resolve().parents[1] / 'app'
package = re.search(r'applicationId\s*=\s*"([^"]+)"', (app/'build.gradle.kts').read_text()).group(1)
clients = json.loads((app/'google-services.json').read_text())['client']
registered = {o['android_info']['certificate_hash'].lower()
              for c in clients if c['client_info']['android_client_info']['package_name'] == package
              for o in c.get('oauth_client', []) if o.get('client_type') == 1
              and o['android_info']['package_name'] == package}
signers = re.findall(r'certificate SHA-1 digest: ([0-9a-fA-F]{40})\b', Path(sys.argv[1]).read_text())
if not signers:
    sys.exit('No signing SHA-1 found in apksigner output')
for sha in signers:
    if sha.lower() not in registered:
        print(f'::warning::{package} signer {sha} missing from local Google OAuth config. Use a registered review key for login tests.')
        if '--warn-only' not in sys.argv:
            sys.exit(1)

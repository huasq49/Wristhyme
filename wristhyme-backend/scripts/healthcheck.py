# SPDX-License-Identifier: AGPL-3.0-or-later
import json
import urllib.request
from pathlib import Path

policy = json.loads(Path('/policy/policy.json').read_text())
assert policy['schema'] == 1
with urllib.request.urlopen('http://127.0.0.1:8780/admin', timeout=2) as response:
    assert response.status == 200

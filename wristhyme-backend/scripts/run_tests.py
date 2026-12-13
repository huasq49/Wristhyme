# SPDX-License-Identifier: AGPL-3.0-or-later
"""Offline package tests. No production requests, deploys or script execution."""
import ast
import os
from pathlib import Path
import subprocess
import sys
import unittest

ROOT = Path(__file__).resolve().parents[1]
for folder in ('scripts', 'lx-runtime', 'gateway', 'admin'):
    sys.path.insert(0, str(ROOT / folder))
os.environ.setdefault('ADMIN_ORIGIN', 'https://localhost:8443')
os.environ.setdefault('TRUSTED_PROXY_IPS', '127.0.0.1,::1,172.30.86.10')

if __name__ == '__main__':
    for folder in ('gateway', 'admin', 'lx-runtime', 'scripts', 'tests'):
        for file in (ROOT / folder).glob('*.py'):
            ast.parse(file.read_text(encoding='utf-8'), filename=str(file))
    suite = unittest.defaultTestLoader.discover(str(ROOT / 'tests'))
    suite.addTests(unittest.defaultTestLoader.discover(str(ROOT / 'lx-runtime'), pattern='test_*.py', top_level_dir=str(ROOT / 'lx-runtime')))
    result = unittest.TextTestRunner(verbosity=2).run(suite)
    sys.exit(0 if result.wasSuccessful() else 1)

# Wristhyme contributors; existing authors retain their copyrights.
# SPDX-License-Identifier: AGPL-3.0-or-later
# Source: lx-runtime/test_security.py; Packaging modifications: 2026-10-01.
# Upstream: guohuiyuan/go-music-dl and music-lib (AGPL-3.0); see THIRD_PARTY_NOTICES.md.
import unittest,socket
from unittest.mock import patch
from safenet import target
class NetworkTests(unittest.TestCase):
    def test_private_blocked(self):
        for value in ('127.0.0.1','10.0.0.1','172.18.0.2','192.168.1.1','169.254.169.254','::1'):
            with patch('socket.getaddrinfo',return_value=[(2,1,6,'',(value,80))]):
                with self.assertRaises(ValueError):target('https://example.com/')
    def test_mixed_dns_blocked(self):
        with patch('socket.getaddrinfo',return_value=[(2,1,6,'',('1.1.1.1',80)),(2,1,6,'',('127.0.0.1',80))]):
                with self.assertRaises(ValueError):target('https://example.com/')
    def test_public(self):
        with patch('socket.getaddrinfo',return_value=[(2,1,6,'',('1.1.1.1',443))]):
            p,ip=target('https://example.com/path');self.assertEqual(ip,'1.1.1.1');self.assertEqual(p.hostname,'example.com')
    def test_schemes_credentials_ports(self):
        for u in ('file:///etc/passwd','ftp://example.com','http://user:pass@example.com','http://example.com:22'):
            with self.assertRaises(ValueError):target(u)
if __name__=='__main__':unittest.main(verbosity=2)

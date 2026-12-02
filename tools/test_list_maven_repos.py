"""Offline tests for list_maven_repos.py against a local mock of the Artifactory API.
Run: python3 -m unittest tools/test_list_maven_repos.py"""
import base64
import http.server
import json
import os
import tempfile
import threading
import unittest

import list_maven_repos as lister

# Characters that break shells, Groovy strings, URLs or ASCII-only code. The real password has ! > . _
AWKWARD_PASSWORDS = [
    "ab!c>d.e_f",
    "pa$$word",
    "it's \"quoted\"",
    "back\\slash",
    "hash#tag%41",
    "space and\ttab",
    "unicode-éü€",
    "=leading-equals=and=more=",
    "`backtick` $(sub) ${var}",
]
USER = "first.last@example.org"


class MockArtifactory(http.server.BaseHTTPRequestHandler):
    """Accepts one known login, blocks the client after repeated failures like the real server."""
    expected = ""
    failures = 0

    def log_message(self, *args):
        pass

    def do_GET(self):
        cls = type(self)
        if cls.failures >= 2:
            return self.reply(403, {"errors": [{"status": 403, "message": "This request is blocked due to recurrent request failures, please try again in 60 second(s)"}]})
        if self.headers.get("Authorization") != cls.expected:
            cls.failures += 1
            return self.reply(401, {"errors": [{"status": 401, "message": "Bad Credentials"}]})
        self.reply(200, [{"key": "libs-release-local", "type": "LOCAL", "packageType": "Maven"}])

    def reply(self, status, body):
        data = json.dumps(body).encode()
        self.send_response(status)
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)


class ListerTest(unittest.TestCase):
    def serve(self, user, password):
        MockArtifactory.expected = "Basic " + base64.b64encode(("%s:%s" % (user, password)).encode("utf-8")).decode()
        MockArtifactory.failures = 0
        server = http.server.HTTPServer(("127.0.0.1", 0), MockArtifactory)
        threading.Thread(target=server.serve_forever, daemon=True).start()
        self.addCleanup(server.shutdown)
        return "http://127.0.0.1:%d/artifactory" % server.server_port

    def env_file(self, user, password, line_ending="\n", quoted=False):
        value = "'%s'" % password if quoted else password
        text = "MAVEN_USER=%s%sMAVEN_PASSWORD=%s%s" % (user, line_ending, value, line_ending)
        handle = tempfile.NamedTemporaryFile("w", suffix=".env", delete=False, encoding="utf-8", newline="")
        handle.write(text)
        handle.close()
        self.addCleanup(os.unlink, handle.name)
        return handle.name

    def test_awkward_passwords_survive_env_file_header_and_http(self):
        for password in AWKWARD_PASSWORDS:
            with self.subTest(password=password):
                base = self.serve(USER, password)
                user, read = lister.read_credentials(self.env_file(USER, password))
                self.assertEqual(password, read)
                status, body = lister.list_repositories(base, user, read)
                self.assertEqual(200, status)
                self.assertEqual("libs-release-local", body[0]["key"])

    def test_windows_line_endings_do_not_end_up_in_the_password(self):
        _, password = lister.read_credentials(self.env_file(USER, "ab!c>d", line_ending="\r\n"))
        self.assertEqual("ab!c>d", password)

    def test_a_wrong_password_gives_401_and_an_actionable_message(self):
        base = self.serve(USER, "right")
        status, body = lister.list_repositories(base, USER, "wrong")
        self.assertEqual(401, status)
        self.assertIn("rejects this user or password", lister.explain_failure(status, body))

    def test_lockout_is_reported_as_a_block_not_as_missing_permission(self):
        base = self.serve(USER, "right")
        lister.list_repositories(base, USER, "wrong")
        lister.list_repositories(base, USER, "wrong")
        status, body = lister.list_repositories(base, USER, "right")
        self.assertEqual(403, status)
        self.assertIn("temporarily blocked", lister.explain_failure(status, body))

    def test_main_sends_exactly_one_request_when_the_login_is_bad(self):
        base = self.serve(USER, "right")
        env = self.env_file(USER, "wrong")
        self.assertEqual(1, lister.main(["--env", env, "--base", base]))
        self.assertEqual(1, MockArtifactory.failures)

    def test_dry_run_sends_nothing(self):
        base = self.serve(USER, "right")
        env = self.env_file(USER, "wrong")
        self.assertEqual(0, lister.main(["--env", env, "--base", base, "--dry-run"]))
        self.assertEqual(0, MockArtifactory.failures)

    def test_missing_variable_is_reported_by_name(self):
        handle = tempfile.NamedTemporaryFile("w", suffix=".env", delete=False)
        handle.write("MAVEN_USER=x\n")
        handle.close()
        self.addCleanup(os.unlink, handle.name)
        with self.assertRaisesRegex(ValueError, "MAVEN_PASSWORD"):
            lister.read_credentials(handle.name)


if __name__ == "__main__":
    unittest.main()

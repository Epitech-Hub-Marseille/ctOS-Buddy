#!/usr/bin/env python3
"""Lists the Artifactory repositories a login can read, with exactly one request.

Reads MAVEN_USER and MAVEN_PASSWORD from an env file as raw text. The file is never passed through
a shell: a password containing > or $ would be cut or expanded there (that already happened once).

Artifactory blocks an IP for a while after repeated failed logins, so this tool never retries and
stops at the first 401 or 403. Use --dry-run to see what would be sent without sending anything.

Usage: tools/list_maven_repos.py [--env docs/buddy/.env] [--base URL] [--dry-run]
"""
import argparse
import base64
import hashlib
import json
import sys
import urllib.error
import urllib.request

DEFAULT_BASE = "https://bluefrogrobotics.jfrog.io/artifactory"
REQUEST_TIMEOUT_SECONDS = 25
LOCKOUT_HINT = "blocked due to recurrent request failures"


def read_credentials(env_path):
    """Returns (user, password) taken verbatim: everything after the first '=' on the line."""
    values = {}
    with open(env_path, encoding="utf-8", newline="") as env_file:
        for line in env_file.read().replace("\r\n", "\n").split("\n"):
            if "=" in line and not line.lstrip().startswith("#"):
                key, value = line.split("=", 1)
                values[key.strip()] = value
    missing = [name for name in ("MAVEN_USER", "MAVEN_PASSWORD") if not values.get(name)]
    if missing:
        raise ValueError("Missing in %s: %s" % (env_path, ", ".join(missing)))
    return values["MAVEN_USER"], values["MAVEN_PASSWORD"]


def basic_auth_header(user, password):
    """HTTP Basic, UTF-8, the same bytes Gradle sends."""
    token = base64.b64encode(("%s:%s" % (user, password)).encode("utf-8")).decode("ascii")
    return "Basic " + token


def fingerprint(value):
    """Short hash for comparing secrets without printing them."""
    return hashlib.sha256(value.encode("utf-8")).hexdigest()[:12]


def list_repositories(base_url, user, password):
    """One GET /api/repositories. Returns (status, repositories or error text)."""
    request = urllib.request.Request(
        base_url.rstrip("/") + "/api/repositories",
        headers={"Authorization": basic_auth_header(user, password), "Accept": "application/json"},
    )
    try:
        with urllib.request.urlopen(request, timeout=REQUEST_TIMEOUT_SECONDS) as response:
            return response.status, json.loads(response.read().decode("utf-8"))
    except urllib.error.HTTPError as error:
        return error.code, error.read().decode("utf-8", "replace")[:300]


def explain_failure(status, body):
    if status == 401:
        return "401: the server rejects this user or password. Do not retry with the same values."
    if status == 403 and LOCKOUT_HINT in str(body):
        return "403: this IP is temporarily blocked after failed logins. Wait a few minutes before trying again."
    if status == 403:
        return "403: the login is valid but has no permission to list repositories."
    return "HTTP %s: %s" % (status, body)


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    parser.add_argument("--env", default="docs/buddy/.env")
    parser.add_argument("--base", default=DEFAULT_BASE)
    parser.add_argument("--dry-run", action="store_true", help="show what would be sent, send nothing")
    args = parser.parse_args(argv)

    user, password = read_credentials(args.env)
    print("user: %d chars (sha %s)  password: %d chars (sha %s)"
          % (len(user), fingerprint(user), len(password), fingerprint(password)))
    if args.dry_run:
        print("would send: GET %s/api/repositories with a Basic header of %d chars"
              % (args.base.rstrip("/"), len(basic_auth_header(user, password))))
        return 0

    status, body = list_repositories(args.base, user, password)
    if status != 200:
        print(explain_failure(status, body), file=sys.stderr)
        return 1
    for repo in body:
        print("%-40s %-10s %s" % (repo["key"], repo.get("type", "?"), repo.get("packageType", "?")))
    return 0


if __name__ == "__main__":
    sys.exit(main())

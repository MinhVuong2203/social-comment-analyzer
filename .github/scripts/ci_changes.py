"""Select component checks for a GitHub Actions run."""

import os
import subprocess

COMPONENT_PATHS = {
    "frontend": ("frontend/", "testing/e2e-selenium/"),
    "backend": ("backend/", "testing/integration/", "testing/api/"),
    "ai": ("ai-service/",),
}


def changed_paths(base):
    if not base or not base.strip("0"):
        return None

    diff = subprocess.run(
        ["git", "diff", "--name-only", "--no-renames", "-z", base, "HEAD", "--"],
        capture_output=True, check=False,
    )
    if diff.returncode:
        print("Base commit unavailable. Run all component checks.")
        return None
    return [os.fsdecode(path) for path in diff.stdout.split(b"\0") if path]


if __name__ == "__main__":
    paths = None
    if os.environ["GITHUB_EVENT_NAME"] != "workflow_dispatch" and os.environ["GITHUB_REF_TYPE"] != "tag":
        paths = changed_paths(os.environ.get("CI_BASE_SHA", ""))

    run_all = paths is None or any(path.startswith(".github/") for path in paths)
    with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as output:
        for component, prefixes in COMPONENT_PATHS.items():
            required = run_all or any(path.startswith(prefixes) for path in paths)
            selection = str(required).lower()
            print(f"{component}={selection}")
            output.write(f"{component}={selection}\n")

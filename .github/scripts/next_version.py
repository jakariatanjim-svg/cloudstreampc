#!/usr/bin/env python3
"""Works out the version a run should carry.

Tags are the only source of truth. A tag is either vX.Y or vX.Y.Z, compared as
numbers, and the dot format of the highest tag decides how the next release
continues. The format only changes when an override asks for it.
"""

import argparse
import os
import re
import subprocess
import sys

TAG = re.compile(r"^v(\d+)\.(\d+)(?:\.(\d+))?$")
OVERRIDE_LONG = re.compile(r"^(\d+)\.(\d+)\.(\d+)$")
OVERRIDE_SHORT = re.compile(r"^(\d+)(?:\.(\d+))?$")


def fail(message):
    print(f"::error::{message}")
    sys.exit(1)


def existing_versions():
    subprocess.run(["git", "fetch", "--tags", "--force", "--quiet"], check=True)
    listing = subprocess.run(
        ["git", "tag", "--list"], check=True, capture_output=True, text=True
    ).stdout

    versions = []
    for line in listing.splitlines():
        match = TAG.match(line.strip())
        if match is None:
            continue
        major = int(match.group(1))
        minor = int(match.group(2))
        patch = int(match.group(3)) if match.group(3) is not None else None
        versions.append((major, minor, patch))
    return versions


def sort_key(version):
    major, minor, patch = version
    # A two-dot tag outranks a one-dot tag carrying the same numbers.
    return major, minor, -1 if patch is None else patch, 0 if patch is None else 1


def tag_of(version):
    major, minor, patch = version
    if patch is None:
        return f"v{major}.{minor}"
    return f"v{major}.{minor}.{patch}"


def next_step(version):
    major, minor, patch = version
    if patch is None:
        return (major + 1, 0, None) if minor == 9 else (major, minor + 1, None)
    if patch != 9:
        return major, minor, patch + 1
    if minor != 9:
        return major, minor + 1, 0
    return major + 1, 0, 0


def parse_override(text):
    long_form = OVERRIDE_LONG.match(text)
    if long_form is not None:
        numbers = [int(part) for part in long_form.groups()]
        if numbers[1] > 9 or numbers[2] > 9:
            fail(f"{text} cannot be used: the middle and last digit run 0-9.")
        return tuple(numbers)

    short_form = OVERRIDE_SHORT.match(text)
    if short_form is not None:
        major = int(short_form.group(1))
        minor = int(short_form.group(2)) if short_form.group(2) is not None else 0
        if minor > 9:
            fail(f"{text} cannot be used: the minor digit runs 0-9.")
        return major, minor, None

    fail(f"{text} is not a version. Use X.Y or X.Y.Z.")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--override", default="", help="version to create instead of the next one")
    args = parser.parse_args()

    versions = existing_versions()
    taken = {tag_of(version) for version in versions}
    highest = max(versions, key=sort_key) if versions else None

    override = args.override.strip()
    if override:
        version = parse_override(override)
        if tag_of(version) in taken:
            fail(f"{tag_of(version)} already exists. Pick another version.")
        if highest is not None and sort_key(version) <= sort_key(highest):
            print(f"::warning::{tag_of(version)} is not above {tag_of(highest)}, the highest release so far.")
    else:
        version = next_step(highest) if highest is not None else (1, 0, None)

    # Never hand out a version that already has a tag.
    while tag_of(version) in taken:
        version = next_step(version)

    tag = tag_of(version)
    value = tag[1:]
    dot_format = "X.Y.Z" if version[2] is not None else "X.Y"

    print(f"Version: {tag} ({dot_format})")
    for line in (f"version={value}", f"tag={tag}", f"format={dot_format}"):
        print(line)

    if os.environ.get("GITHUB_OUTPUT"):
        with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as handle:
            handle.write(f"version={value}\ntag={tag}\nformat={dot_format}\n")


if __name__ == "__main__":
    main()

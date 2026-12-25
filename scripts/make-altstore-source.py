#!/usr/bin/env python3
"""Builds the AltStore / SideStore source file (altstore.json) for one release.

Usage:
  python scripts/make-altstore-source.py --ipa Hejtownik-v1.2.3-ios-unsigned.ipa --tag v1.2.3 --repo owner/name --output altstore.json

Bundle id and minimum iOS version come from ios/project.yml; version and build number from the Info.plist inside the IPA;
size from the IPA file itself. Python standard library only.
"""
import argparse
import datetime
import json
import os
import plistlib
import re
import sys
import zipfile

SOURCE_NAME = "Hejtownik"
SOURCE_IDENTIFIER = "pl.hejtownik.source"
SOURCE_SUBTITLE = "Nieoficjalny klient Hejto.pl na iOS"
SOURCE_DESCRIPTION = "Nieoficjalna aplikacja do przeglądania Hejto.pl. Źródło dla AltStore, SideStore i Feather."
APP_NAME = "Hejtownik"
APP_SUBTITLE = "Nieoficjalny klient Hejto.pl"
APP_DESCRIPTION = (
    "Nieoficjalny klient serwisu Hejto.pl: kanał wpisów, wpisy z komentarzami, profile, wyszukiwanie. "
    "Bez reklam i śledzenia; aplikacja łączy się wyłącznie z Hejto.pl."
)
DEVELOPER_NAME = "Hejtownik"
TINT_COLOR = "F2542D"
DEFAULT_PROJECT = os.path.join(os.path.dirname(os.path.abspath(__file__)), os.pardir, "ios", "project.yml")
DEFAULT_ICON_PATH = "android/app/src/main/res/drawable-nodpi/ic_launcher_foreground.png"

SOURCE_KEYS = ("name", "identifier", "apps")
APP_KEYS = (
    "name",
    "bundleIdentifier",
    "developerName",
    "subtitle",
    "localizedDescription",
    "iconURL",
    "tintColor",
    "versions",
)
VERSION_KEYS = ("version", "buildVersion", "date", "downloadURL", "size", "minOSVersion")


class SourceError(Exception):
    pass


def read_project_values(text):
    targets = re.search(r"^targets:\s*$(.*?)(?=^\S|\Z)", text, re.S | re.M)
    if targets is None:
        raise SourceError("project.yml has no targets section")
    chunks = re.split(r"^  (?=[A-Za-z0-9_]+:\s*$)", targets.group(1), flags=re.M)
    app_chunks = [c for c in chunks if re.search(r"^\s+type:\s*application\s*$", c, re.M)]
    if len(app_chunks) != 1:
        raise SourceError("expected exactly one application target in project.yml, found %d" % len(app_chunks))
    bundle = re.search(r"^\s+PRODUCT_BUNDLE_IDENTIFIER:\s*\"?([A-Za-z0-9.\-]+)\"?\s*$", app_chunks[0], re.M)
    if bundle is None:
        raise SourceError("the application target has no PRODUCT_BUNDLE_IDENTIFIER")
    minimum = re.search(r"^\s+IPHONEOS_DEPLOYMENT_TARGET:\s*\"?([0-9]+(?:\.[0-9]+)*)\"?\s*$", text, re.M)
    if minimum is None:
        raise SourceError("project.yml has no IPHONEOS_DEPLOYMENT_TARGET")
    return bundle.group(1), minimum.group(1)


def read_ipa_info(path):
    with zipfile.ZipFile(path) as archive:
        names = [n for n in archive.namelist() if re.fullmatch(r"Payload/[^/]+\.app/Info\.plist", n)]
        if len(names) != 1:
            raise SourceError("expected exactly one Payload/<name>.app/Info.plist in the IPA, found %d" % len(names))
        info = plistlib.loads(archive.read(names[0]))
    for key in ("CFBundleIdentifier", "CFBundleShortVersionString", "CFBundleVersion"):
        value = info.get(key)
        if not isinstance(value, str) or not value:
            raise SourceError("Info.plist in the IPA has no %s" % key)
    return {
        "bundleIdentifier": info["CFBundleIdentifier"],
        "version": info["CFBundleShortVersionString"],
        "buildVersion": info["CFBundleVersion"],
    }


def build_source(*, repo, tag, ipa_name, bundle_id, min_os, version, build_version, size, date, icon_url):
    download_url = "https://github.com/%s/releases/download/%s/%s" % (repo, tag, ipa_name)
    return {
        "name": SOURCE_NAME,
        "identifier": SOURCE_IDENTIFIER,
        "subtitle": SOURCE_SUBTITLE,
        "description": SOURCE_DESCRIPTION,
        "iconURL": icon_url,
        "website": "https://github.com/%s" % repo,
        "tintColor": TINT_COLOR,
        "apps": [
            {
                "name": APP_NAME,
                "bundleIdentifier": bundle_id,
                "developerName": DEVELOPER_NAME,
                "subtitle": APP_SUBTITLE,
                "localizedDescription": APP_DESCRIPTION,
                "iconURL": icon_url,
                "tintColor": TINT_COLOR,
                "versions": [
                    {
                        "version": version,
                        "buildVersion": build_version,
                        "date": date,
                        "downloadURL": download_url,
                        "size": size,
                        "minOSVersion": min_os,
                    }
                ],
            }
        ],
    }


def validate_source(source):
    missing = [k for k in SOURCE_KEYS if k not in source]
    if missing:
        raise SourceError("source is missing %s" % ", ".join(missing))
    if not source["apps"]:
        raise SourceError("source has no apps")
    for app in source["apps"]:
        missing = [k for k in APP_KEYS if not app.get(k)]
        if missing:
            raise SourceError("app is missing %s" % ", ".join(missing))
        if not app["versions"]:
            raise SourceError("app has no versions")
        for entry in app["versions"]:
            missing = [k for k in VERSION_KEYS if k not in entry or entry[k] in ("", None)]
            if missing:
                raise SourceError("version is missing %s" % ", ".join(missing))
            if not isinstance(entry["size"], int) or isinstance(entry["size"], bool) or entry["size"] <= 0:
                raise SourceError("version size must be a positive integer of bytes")
            if not entry["downloadURL"].startswith("https://"):
                raise SourceError("downloadURL must be https")
            if not re.fullmatch(r"\d{4}-\d{2}-\d{2}", entry["date"]):
                raise SourceError("date must be YYYY-MM-DD")
    return source


def make_source(*, ipa, tag, repo, project_text, date, icon_url):
    bundle_id, min_os = read_project_values(project_text)
    info = read_ipa_info(ipa)
    if info["bundleIdentifier"] != bundle_id:
        raise SourceError(
            "the IPA bundle id %s differs from %s in project.yml" % (info["bundleIdentifier"], bundle_id)
        )
    source = build_source(
        repo=repo,
        tag=tag,
        ipa_name=os.path.basename(ipa),
        bundle_id=bundle_id,
        min_os=min_os,
        version=info["version"],
        build_version=info["buildVersion"],
        size=os.path.getsize(ipa),
        date=date,
        icon_url=icon_url,
    )
    return validate_source(source)


def parse_args(argv):
    parser = argparse.ArgumentParser(description="Build altstore.json for a release.")
    parser.add_argument("--ipa", required=True)
    parser.add_argument("--tag", required=True)
    parser.add_argument("--repo", required=True, help="owner/name")
    parser.add_argument("--output", required=True)
    parser.add_argument("--project", default=DEFAULT_PROJECT)
    parser.add_argument("--icon-url")
    parser.add_argument("--date")
    return parser.parse_args(argv)


def main(argv=None):
    args = parse_args(sys.argv[1:] if argv is None else argv)
    if not re.fullmatch(r"[A-Za-z0-9_.\-]+/[A-Za-z0-9_.\-]+", args.repo):
        print("error: --repo must look like owner/name", file=sys.stderr)
        return 1
    date = args.date or datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%d")
    icon_url = args.icon_url or "https://raw.githubusercontent.com/%s/%s/%s" % (args.repo, args.tag, DEFAULT_ICON_PATH)
    try:
        with open(args.project, encoding="utf-8") as handle:
            project_text = handle.read()
        source = make_source(
            ipa=args.ipa, tag=args.tag, repo=args.repo, project_text=project_text, date=date, icon_url=icon_url
        )
    except (SourceError, OSError, zipfile.BadZipFile, plistlib.InvalidFileException) as error:
        print("error: %s" % error, file=sys.stderr)
        return 1
    with open(args.output, "w", encoding="utf-8", newline="\n") as handle:
        json.dump(source, handle, ensure_ascii=False, indent=2)
        handle.write("\n")
    return 0


if __name__ == "__main__":
    sys.exit(main())

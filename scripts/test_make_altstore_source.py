import importlib.util
import json
import os
import plistlib
import tempfile
import unittest
import zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
SPEC = importlib.util.spec_from_file_location("make_altstore_source", os.path.join(HERE, "make-altstore-source.py"))
mod = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(mod)

PROJECT = """name: Hejtownik
settings:
  base:
    IPHONEOS_DEPLOYMENT_TARGET: "26.0"
targets:
  HejtownikKit:
    type: framework
    settings:
      base:
        PRODUCT_BUNDLE_IDENTIFIER: pl.hejtownik.kit
  Hejtownik:
    type: application
    settings:
      base:
        PRODUCT_BUNDLE_IDENTIFIER: pl.hejtownik.ios
        PRODUCT_NAME: Hejtownik
  HejtownikKitTests:
    type: bundle.unit-test
    settings:
      base:
        PRODUCT_BUNDLE_IDENTIFIER: pl.hejtownik.kit.tests
schemes:
  Hejtownik:
    build:
      targets:
        Hejtownik: all
"""


def write_ipa(path, bundle_id="pl.hejtownik.ios", version="1.2.3", build="7", binary=False, extra_plist=False):
    info = {"CFBundleIdentifier": bundle_id, "CFBundleShortVersionString": version, "CFBundleVersion": build}
    fmt = plistlib.FMT_BINARY if binary else plistlib.FMT_XML
    with zipfile.ZipFile(path, "w") as archive:
        archive.writestr("Payload/Hejtownik.app/Info.plist", plistlib.dumps(info, fmt=fmt))
        archive.writestr("Payload/Hejtownik.app/Hejtownik", b"\x00" * 100)
        if extra_plist:
            archive.writestr("Payload/Other.app/Info.plist", plistlib.dumps(info, fmt=fmt))


class ProjectTest(unittest.TestCase):
    def test_reads_the_application_target_not_the_kit_or_tests(self):
        self.assertEqual(mod.read_project_values(PROJECT), ("pl.hejtownik.ios", "26.0"))

    def test_reads_the_real_project_file(self):
        with open(mod.DEFAULT_PROJECT, encoding="utf-8") as handle:
            bundle_id, min_os = mod.read_project_values(handle.read())
        self.assertRegex(bundle_id, r"^[a-z]+(\.[a-z0-9]+)+$")
        self.assertRegex(min_os, r"^\d+(\.\d+)*$")

    def test_no_deployment_target_is_an_error(self):
        with self.assertRaises(mod.SourceError):
            mod.read_project_values(PROJECT.replace("IPHONEOS_DEPLOYMENT_TARGET", "OTHER"))

    def test_no_application_target_is_an_error(self):
        with self.assertRaises(mod.SourceError):
            mod.read_project_values(PROJECT.replace("type: application", "type: framework"))


class IpaTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.ipa = os.path.join(self.tmp.name, "Hejtownik-v1.2.3-ios-unsigned.ipa")

    def test_reads_version_and_build_from_xml_and_binary_plists(self):
        for binary in (False, True):
            write_ipa(self.ipa, binary=binary)
            self.assertEqual(
                mod.read_ipa_info(self.ipa),
                {"bundleIdentifier": "pl.hejtownik.ios", "version": "1.2.3", "buildVersion": "7"},
            )

    def test_two_apps_in_one_ipa_is_an_error(self):
        write_ipa(self.ipa, extra_plist=True)
        with self.assertRaises(mod.SourceError):
            mod.read_ipa_info(self.ipa)

    def test_missing_version_is_an_error(self):
        with zipfile.ZipFile(self.ipa, "w") as archive:
            archive.writestr("Payload/A.app/Info.plist", plistlib.dumps({"CFBundleIdentifier": "x"}))
        with self.assertRaises(mod.SourceError):
            mod.read_ipa_info(self.ipa)


class SourceTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.ipa = os.path.join(self.tmp.name, "Hejtownik-v1.2.3-ios-unsigned.ipa")
        write_ipa(self.ipa)

    def make(self, **overrides):
        values = dict(
            ipa=self.ipa,
            tag="v1.2.3",
            repo="someone/hejtownik",
            project_text=PROJECT,
            date="2026-12-25",
            icon_url="https://example.test/icon.png",
        )
        values.update(overrides)
        return mod.make_source(**values)

    def test_has_every_required_key_with_the_computed_values(self):
        source = self.make()
        for key in mod.SOURCE_KEYS:
            self.assertIn(key, source)
        app = source["apps"][0]
        for key in mod.APP_KEYS:
            self.assertTrue(app[key], key)
        entry = app["versions"][0]
        for key in mod.VERSION_KEYS:
            self.assertIn(key, entry)
        self.assertEqual(app["bundleIdentifier"], "pl.hejtownik.ios")
        self.assertEqual(entry["version"], "1.2.3")
        self.assertEqual(entry["buildVersion"], "7")
        self.assertEqual(entry["minOSVersion"], "26.0")
        self.assertEqual(entry["date"], "2026-12-25")
        self.assertEqual(entry["size"], os.path.getsize(self.ipa))
        self.assertEqual(
            entry["downloadURL"],
            "https://github.com/someone/hejtownik/releases/download/v1.2.3/Hejtownik-v1.2.3-ios-unsigned.ipa",
        )

    def test_survives_a_json_round_trip(self):
        source = self.make()
        self.assertEqual(json.loads(json.dumps(source, ensure_ascii=False)), source)

    def test_bundle_id_mismatch_is_an_error(self):
        write_ipa(self.ipa, bundle_id="com.other.app")
        with self.assertRaises(mod.SourceError):
            self.make()

    def test_validation_rejects_a_missing_or_bad_field(self):
        for mutate in (
            lambda s: s["apps"][0]["versions"][0].pop("downloadURL"),
            lambda s: s["apps"][0]["versions"][0].update(size=0),
            lambda s: s["apps"][0]["versions"][0].update(size="12"),
            lambda s: s["apps"][0]["versions"][0].update(date="25.12.2026"),
            lambda s: s["apps"][0]["versions"][0].update(downloadURL="http://x/y.ipa"),
            lambda s: s["apps"][0].pop("bundleIdentifier"),
            lambda s: s["apps"][0].update(versions=[]),
            lambda s: s.update(apps=[]),
            lambda s: s.pop("identifier"),
        ):
            source = self.make()
            mutate(source)
            with self.assertRaises(mod.SourceError):
                mod.validate_source(source)

    def test_main_writes_the_file(self):
        project = os.path.join(self.tmp.name, "project.yml")
        with open(project, "w", encoding="utf-8") as handle:
            handle.write(PROJECT)
        output = os.path.join(self.tmp.name, "altstore.json")
        code = mod.main(
            [
                "--ipa", self.ipa, "--tag", "v1.2.3", "--repo", "someone/hejtownik",
                "--output", output, "--project", project, "--date", "2026-12-25",
            ]
        )
        self.assertEqual(code, 0)
        with open(output, encoding="utf-8") as handle:
            written = json.load(handle)
        self.assertEqual(written["apps"][0]["versions"][0]["version"], "1.2.3")
        self.assertTrue(written["apps"][0]["iconURL"].startswith("https://raw.githubusercontent.com/someone/hejtownik/v1.2.3/"))

    def test_main_fails_without_writing_on_a_bad_ipa(self):
        broken = os.path.join(self.tmp.name, "broken.ipa")
        with open(broken, "wb") as handle:
            handle.write(b"not a zip")
        output = os.path.join(self.tmp.name, "altstore.json")
        code = mod.main(["--ipa", broken, "--tag", "v1", "--repo", "a/b", "--output", output])
        self.assertEqual(code, 1)
        self.assertFalse(os.path.exists(output))

    def test_main_rejects_a_malformed_repo(self):
        code = mod.main(["--ipa", self.ipa, "--tag", "v1", "--repo", "nope", "--output", os.path.join(self.tmp.name, "o.json")])
        self.assertEqual(code, 1)


if __name__ == "__main__":
    unittest.main()

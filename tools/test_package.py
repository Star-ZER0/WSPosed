import hashlib
from pathlib import Path
import stat
import tempfile
import unittest
import zipfile

from package import package


class PackageTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.out = Path(self.temp.name)
        self.module = self.out / "module"
        self.module.mkdir()
        self.properties = "id=zygisk_wearlspm\nversion=1.0\nversionCode=1\ndescription=Module\n"
        (self.module / "module.prop").write_text(self.properties)
        manifest = []
        for name in ("patcher.jar", "bootstrap.dex"):
            data = name.encode()
            (self.module / name).write_bytes(data)
            manifest.append(f"{hashlib.sha256(data).hexdigest()}  {name}")
        (self.module / "engine.sha256").write_text("\n".join(manifest) + "\n")
        for name in ("customize.sh", "common.sh", "post-fs-data.sh", "app_process", "prepare.sh", "action.sh"):
            (self.module / name).write_text("#!/system/bin/sh\n")
        (self.module / "skip_mount").touch()
        installer = self.module / "META-INF/com/google/android/update-binary"
        installer.parent.mkdir(parents=True)
        installer.write_text("#!/sbin/sh\n")
        installer.with_name("updater-script").write_text("#MAGISK\n")
        self.aapt2 = self.out / "aapt2"
        self.aapt2.write_text(
            "#!/usr/bin/env python3\n"
            "import sys\n"
            "assert sys.argv[1:3] == ['dump', 'badging']\n"
            "print(\"package: name='org.lsposed.manager' versionCode='7' versionName='0.2.0' platformBuildVersionName='37'\")\n"
        )
        self.aapt2.chmod(0o755)

    def test_combined_zip_contains_exact_apk_and_updates_version(self):
        apk = b"signed APK output"
        (self.out / "manager.apk").write_bytes(apk)
        result = package(self.out, "all", self.aapt2)
        self.assertEqual(result.name, "WSPosed-v0.2.0.zip")
        with zipfile.ZipFile(result) as archive:
            self.assertEqual(archive.read("manager.apk"), apk)
            prop = archive.read("module.prop").decode()
            self.assertIn("version=0.2.0\nversionCode=7\n", prop)
            self.assertIn("description=Module\n", prop)
            for name in ("customize.sh", "META-INF/com/google/android/update-binary"):
                self.assertEqual(stat.S_IMODE(archive.getinfo(name).external_attr >> 16), 0o755)
            self.assertEqual(stat.S_IMODE(archive.getinfo("manager.apk").external_attr >> 16), 0o644)
            self.assertIn("skip_mount", archive.namelist())
            self.assertEqual(archive.testzip(), None)
        self.assertEqual((self.module / "module.prop").read_text(), self.properties)
        first = result.read_bytes()
        self.assertEqual(package(self.out, "all", self.aapt2).read_bytes(), first)

    def test_zygisk_only_ignores_stale_manager_and_preserves_module_version(self):
        (self.out / "manager.apk").write_bytes(b"stale APK")
        result = package(self.out, "zygisk")
        self.assertEqual(result.name, "WSPosed-v1.0-template.zip")
        with zipfile.ZipFile(result) as archive:
            self.assertNotIn("manager.apk", archive.namelist())
            self.assertEqual(archive.read("module.prop").decode(), self.properties)

    def test_manager_only_requires_no_module_or_android_sdk(self):
        apk = self.out / "manager.apk"
        apk.write_bytes(b"APK")
        (self.module / "module.prop").unlink()
        self.assertEqual(package(self.out, "manager"), apk)
        self.assertFalse(list(self.out.glob("*.zip")))

    def test_missing_apk_does_not_produce_installable_zip(self):
        with self.assertRaisesRegex(ValueError, "manager.apk"):
            package(self.out, "all", self.aapt2)
        self.assertFalse(list(self.out.glob("*.zip")))

    def test_corrupt_engine_is_rejected(self):
        (self.module / "bootstrap.dex").write_bytes(b"corrupt")
        with self.assertRaisesRegex(ValueError, "engine.sha256"):
            package(self.out, "zygisk")

    def test_module_must_not_embed_an_apk(self):
        (self.module / "manager.apk").write_bytes(b"unexpected")
        with self.assertRaisesRegex(ValueError, "must not contain"):
            package(self.out, "zygisk")


if __name__ == "__main__":
    unittest.main()

import os
import subprocess
import sys
import tempfile
import unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import gate  # noqa: E402

SALT = bytes.fromhex("00112233445566778899aabbccddeeff")


def hashes_for(*entries):
    return set(gate.hash_entries(list(enumerate(entries, 1)), SALT))


def hits_in(text, hashes):
    return gate.scan_lines(list(enumerate(text.splitlines(), 1)), SALT, hashes)


class NormalisationTest(unittest.TestCase):
    def test_phone_formats_hash_equal(self):
        self.assertEqual(gate.entry_tokens("+34 600 000 099"), gate.entry_tokens("34600000099"))
        self.assertEqual(gate.entry_tokens("0034 600-000-099")[0], "34600000099")

    def test_spanish_number_matches_without_country_code(self):
        hashes = hashes_for("+34 600 000 099")
        self.assertEqual(hits_in('wa.me/34600000099', hashes), [1])
        self.assertEqual(hits_in("call 600 000 099 now", hashes), [1])
        self.assertEqual(hits_in('"+34 600 000 099"', hashes), [1])
        self.assertEqual(hits_in("34600000099@s.whatsapp.net", hashes), [1])

    def test_multi_word_name_ignores_case_accents_and_punctuation(self):
        hashes = hashes_for("Jane Roe", "Clínica Dental Roe")
        self.assertEqual(hits_in("by JANE   Roe.", hashes), [1])
        self.assertEqual(hits_in("// CLINICA-dental, Roe", hashes), [1])
        self.assertEqual(hits_in("jane wrote to roe", hashes), [])

    def test_ip_and_email(self):
        hashes = hashes_for("10.9.8.7", "Owner@Example.org")
        self.assertEqual(hits_in("host=10.9.8.7;", hashes), [1])
        self.assertEqual(hits_in("host=10.9.8.70", hashes), [])
        self.assertEqual(hits_in("to: owner@example.org", hashes), [1])

    def test_entry_with_too_many_words_is_rejected(self):
        with self.assertRaises(ValueError):
            gate.entry_tokens("one two three four")

    def test_short_digit_entry_is_rejected(self):
        with self.assertRaises(ValueError):
            gate.entry_tokens("12345")


class ScanTest(unittest.TestCase):
    def test_clean_text_has_no_hits(self):
        hashes = hashes_for("+34 600 000 099", "Jane Roe", "10.9.8.7")
        text = "public class Foo {\n  String phone = \"+34 600 000 001\";\n  // example.com 127.0.0.1\n}\n"
        self.assertEqual(hits_in(text, hashes), [])

    def test_hit_reports_line_numbers_only(self):
        hashes = hashes_for("Jane Roe")
        self.assertEqual(hits_in("ok\nsee jane roe\nok", hashes), [2])


class RepoScanTest(unittest.TestCase):
    def setUp(self):
        self.dir = tempfile.TemporaryDirectory()
        self.root = self.dir.name
        self.hash_file = os.path.join(self.root, "..", "gate-test-%d.sha256" % os.getpid())
        self.hash_file = os.path.abspath(self.hash_file)
        gate.write_hash_file(self.hash_file, SALT, sorted(hashes_for("Jane Roe", "+34 600 000 099")))
        self.git("init", "-q")
        self.git("config", "user.email", "t@example.com")
        self.git("config", "user.name", "t")

    def tearDown(self):
        os.remove(self.hash_file)
        self.dir.cleanup()

    def git(self, *args):
        subprocess.run(["git"] + list(args), cwd=self.root, check=True, capture_output=True)

    def write(self, name, text):
        with open(os.path.join(self.root, name), "w", encoding="utf-8") as f:
            f.write(text)

    def test_all_files_finds_hit_and_clean_file_passes(self):
        self.write("clean.txt", "nothing here\n")
        self.assertEqual(gate.scan_repo(self.root, self.hash_file), [])
        self.write("dirty.txt", "a\nb\nphone 600000099\n")
        self.assertEqual(gate.scan_repo(self.root, self.hash_file), ["dirty.txt:3"])

    def test_diff_mode_scans_only_added_lines(self):
        self.write("a.txt", "old jane roe line\n")
        self.git("add", "-A")
        self.git("commit", "-q", "-m", "base")
        self.git("tag", "base")
        self.write("a.txt", "old jane roe line\nnew clean line\n")
        self.write("b.txt", "x\nJane Roe\n")
        self.git("add", "-A")
        self.git("commit", "-q", "-m", "change")
        self.assertEqual(gate.scan_repo(self.root, self.hash_file, "base...HEAD"), ["b.txt:2"])

    def test_binary_files_are_skipped(self):
        with open(os.path.join(self.root, "x.bin"), "wb") as f:
            f.write(b"\0jane roe")
        self.assertEqual(gate.scan_repo(self.root, self.hash_file), [])


if __name__ == "__main__":
    unittest.main()

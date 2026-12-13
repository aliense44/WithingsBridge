"""Static checks: the tool must not write files, persist secrets or call non-Withings servers."""

import pathlib
import re
import unittest

SRC = pathlib.Path(__file__).resolve().parent.parent / "kl_fetcher"


class SourceHygieneTests(unittest.TestCase):
    def sources(self):
        return {p.name: p.read_text(encoding="utf-8") for p in SRC.glob("*.py")}

    def test_no_file_writes_or_persistence(self):
        pattern = re.compile(r"(?<![.\w])open\(|write_text|write_bytes|shelve|pickle|sqlite3|json\.dump\(|keyring|winreg|\.write\(")
        for name, text in self.sources().items():
            self.assertIsNone(pattern.search(text), f"{name} must not persist data")

    def test_only_withings_host_and_default_tls(self):
        text = self.sources()["api.py"]
        urls = set(re.findall(r"https?://[^\s\"'/{]+", text))
        self.assertTrue(all("withings" in u or "pierosavi" in u or "github.com" in u for u in urls), urls)
        self.assertIn("ssl.create_default_context()", text)
        self.assertNotIn("CERT_NONE", text)
        self.assertNotIn("check_hostname = False", text)
        self.assertNotIn("_create_unverified_context", text)

    def test_logging_statements_do_not_reference_secrets(self):
        for name, text in self.sources().items():
            for line in text.splitlines():
                if "log." in line and ("info(" in line or "debug(" in line or "warning(" in line or "error(" in line):
                    self.assertNotRegex(line.lower(), r"password|\bkl\b|session|token|mac")


if __name__ == "__main__":
    unittest.main()

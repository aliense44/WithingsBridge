from __future__ import annotations

import hashlib
import json
import struct
import sys
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from cryptography.hazmat.primitives.ciphers.aead import AESGCM

TOOLS_DIR = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(TOOLS_DIR))

import decrypt_wpp_capture as decoder  # noqa: E402


PASSWORD = "wppx-export-password-2026"
CAPTURED_AT = 1_800_000_123_456
SAMPLE_PAYLOADS = [
    bytes((0x01, 0x16, 0x00, 0x00)),
    bytes((0x01, 0x17, 0x00, 0x03, 0x01, 0x02, 0x03)),
    bytes((0x01, 0x00, 0x00, 0x00)),
]


def make_plaintext(
    payloads: list[bytes] | None = None,
    *,
    version: int = 1,
    expected: int = 3,
    actual: int = 3,
    object_count: int = 17,
    trailing: bytes = b"",
) -> bytes:
    selected = SAMPLE_PAYLOADS if payloads is None else payloads
    result = bytearray(struct.pack(">Iqiiii", version, CAPTURED_AT, expected, actual, object_count, len(selected)))
    for payload in selected:
        result.extend(struct.pack(">i", len(payload)))
        result.extend(payload)
    result.extend(trailing)
    return bytes(result)


def encrypt_fixture(plaintext: bytes, password: str = PASSWORD) -> bytes:
    salt = bytes(range(decoder.SALT_LENGTH))
    iv = bytes(range(16, 16 + decoder.IV_LENGTH))
    header = decoder.WPPX_HEADER + salt + iv
    key = hashlib.pbkdf2_hmac(
        "sha256",
        password.encode("utf-8"),
        salt,
        decoder.PBKDF2_ITERATIONS,
        dklen=decoder.KEY_LENGTH,
    )
    return header + AESGCM(key).encrypt(iv, plaintext, header)


class WppCaptureDecoderTests(unittest.TestCase):
    def test_round_trip_decodes_metadata_and_preserves_every_payload_byte(self) -> None:
        decoded = decoder.decrypt_wppx(encrypt_fixture(make_plaintext()), PASSWORD)

        self.assertEqual("WPP diagnostic capture", decoded["format"])
        self.assertEqual(1, decoded["format_version"])
        self.assertEqual(CAPTURED_AT, decoded["captured_at_epoch_millis"])
        self.assertEqual(3, decoded["expected_measurement_count"])
        self.assertEqual(3, decoded["parsed_measurement_count"])
        self.assertEqual(17, decoded["tlv_object_count"])
        self.assertEqual("match", decoded["completeness"])
        self.assertEqual([payload.hex() for payload in SAMPLE_PAYLOADS], decoded["payloads_hex"])
        self.assertEqual(sum(map(len, SAMPLE_PAYLOADS)), decoded["total_payload_bytes"])

    def test_missing_expected_count_is_unknown(self) -> None:
        decoded = decoder.decode_plaintext(make_plaintext(expected=-1, actual=3))
        self.assertIsNone(decoded["expected_measurement_count"])
        self.assertEqual("unknown", decoded["completeness"])

    def test_different_expected_and_actual_count_is_mismatch(self) -> None:
        decoded = decoder.decode_plaintext(make_plaintext(expected=4, actual=3))
        self.assertEqual("mismatch", decoded["completeness"])

    def test_negative_non_sentinel_expected_count_is_preserved_but_unknown(self) -> None:
        decoded = decoder.decode_plaintext(make_plaintext(expected=-2, actual=3))
        self.assertEqual(-2, decoded["expected_measurement_count"])
        self.assertEqual("unknown", decoded["completeness"])

    def test_wrong_password_or_modified_archive_fails_gcm_authentication(self) -> None:
        archive = encrypt_fixture(make_plaintext())
        with self.assertRaises(decoder.CaptureAuthenticationError):
            decoder.decrypt_wppx(archive, "a-different-password-2026")

        corrupted = bytearray(archive)
        corrupted[-1] ^= 0x01
        with self.assertRaises(decoder.CaptureAuthenticationError):
            decoder.decrypt_wppx(bytes(corrupted), PASSWORD)

    def test_rejects_unknown_container_and_plaintext_versions(self) -> None:
        with self.assertRaisesRegex(decoder.CaptureFormatError, "WPPX archive version"):
            decoder.decrypt_wppx(b"WPPX\x02" + bytes(decoder.SALT_LENGTH + decoder.IV_LENGTH + 16), PASSWORD)
        with self.assertRaisesRegex(decoder.CaptureFormatError, "payload version"):
            decoder.decrypt_wppx(encrypt_fixture(make_plaintext(version=2)), PASSWORD)

    def test_rejects_truncated_and_trailing_plaintext(self) -> None:
        truncated = make_plaintext()[:-1]
        trailing = make_plaintext(trailing=b"\x00")
        with self.assertRaisesRegex(decoder.CaptureFormatError, "truncated"):
            decoder.decode_plaintext(truncated)
        with self.assertRaisesRegex(decoder.CaptureFormatError, "trailing"):
            decoder.decode_plaintext(trailing)

    def test_rejects_invalid_payload_count_length_and_total_size(self) -> None:
        bad_count = bytearray(make_plaintext())
        struct.pack_into(">i", bad_count, 24, decoder.MAX_PAYLOAD_COUNT + 1)
        with self.assertRaisesRegex(decoder.CaptureFormatError, "payload count"):
            decoder.decode_plaintext(bytes(bad_count))

        bad_length = bytearray(make_plaintext())
        struct.pack_into(">i", bad_length, decoder.PLAINTEXT_FIXED_LENGTH, -1)
        with self.assertRaisesRegex(decoder.CaptureFormatError, "negative length"):
            decoder.decode_plaintext(bytes(bad_length))

        too_large = make_plaintext([bytes(decoder.MAX_RAW_PAYLOAD_BYTES + 1)])
        with self.assertRaisesRegex(decoder.CaptureFormatError, "2 MiB"):
            decoder.decode_plaintext(too_large)

    def test_output_is_created_without_overwriting_existing_files(self) -> None:
        archive = encrypt_fixture(make_plaintext())
        with tempfile.TemporaryDirectory() as temporary_directory:
            directory = Path(temporary_directory)
            source = directory / "capture.wppx"
            destination = directory / "capture.json"
            source.write_bytes(archive)

            with patch.object(decoder.getpass, "getpass", return_value=PASSWORD):
                decoder.decrypt_archive(source, destination)
            output = json.loads(destination.read_text(encoding="utf-8"))
            self.assertEqual([payload.hex() for payload in SAMPLE_PAYLOADS], output["payloads_hex"])

            destination.write_text("keep this", encoding="utf-8")
            with self.assertRaises(FileExistsError):
                decoder.decrypt_archive(source, destination)
            self.assertEqual("keep this", destination.read_text(encoding="utf-8"))

            with self.assertRaisesRegex(ValueError, "same as the input"):
                decoder.decrypt_archive(source, source)

    def test_rejects_short_password_before_kdf(self) -> None:
        with self.assertRaisesRegex(decoder.CaptureFormatError, "12 characters"):
            decoder.decrypt_wppx(encrypt_fixture(make_plaintext()), "short")


if __name__ == "__main__":
    unittest.main()

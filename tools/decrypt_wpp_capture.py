#!/usr/bin/env python3
"""Decrypt a portable Withings Bridge WPPX v1 capture into a JSON inspection file.

Install the dependency with: py -m pip install cryptography
The passphrase is requested interactively; it is never accepted as a command-line argument.
"""
from __future__ import annotations

import argparse
import getpass
import hashlib
import json
import struct
import sys
from datetime import datetime, timezone
from pathlib import Path

try:
    from cryptography.exceptions import InvalidTag
    from cryptography.hazmat.primitives.ciphers.aead import AESGCM
except ImportError as exc:  # pragma: no cover - depends on the user's environment
    raise SystemExit(
        "Missing dependency 'cryptography'. Install it with: py -m pip install cryptography"
    ) from exc

WPPX_MAGIC = b"WPPX"
WPPX_VERSION = 1
WPPX_HEADER = WPPX_MAGIC + bytes((WPPX_VERSION,))
SALT_LENGTH = 16
IV_LENGTH = 12
TAG_LENGTH = 16
HEADER_LENGTH = len(WPPX_HEADER) + SALT_LENGTH + IV_LENGTH
PBKDF2_ITERATIONS = 310_000
KEY_LENGTH = 32
MIN_PASSWORD_LENGTH = 12
MAX_RAW_PAYLOAD_BYTES = 2 * 1024 * 1024
MAX_PAYLOAD_COUNT = 4096
MAX_METADATA_ALLOWANCE = 64 * 1024
PLAINTEXT_FIXED_LENGTH = 28
MAX_PLAINTEXT_LENGTH = MAX_RAW_PAYLOAD_BYTES + MAX_METADATA_ALLOWANCE
MAX_ARCHIVE_LENGTH = HEADER_LENGTH + MAX_PLAINTEXT_LENGTH + TAG_LENGTH
MIN_ARCHIVE_LENGTH = HEADER_LENGTH + PLAINTEXT_FIXED_LENGTH + 4 + TAG_LENGTH


class CaptureFormatError(ValueError):
    """The archive or decrypted payload is malformed or unsupported."""


class CaptureAuthenticationError(ValueError):
    """AES-GCM authentication failed; password or archive integrity is invalid."""


def _wipe(buffer: bytearray | None) -> None:
    if buffer is not None:
        buffer[:] = b"\x00" * len(buffer)


def _read_exact(data: bytes | bytearray, offset: int, length: int, label: str) -> tuple[bytes, int]:
    if length < 0:
        raise CaptureFormatError(f"Invalid negative {label} length.")
    end = offset + length
    if end > len(data):
        raise CaptureFormatError(f"Archive is truncated while reading {label}.")
    return bytes(data[offset:end]), end


def decode_plaintext(plaintext: bytes | bytearray) -> dict[str, object]:
    """Validate the versioned WPPD plaintext body and return a lossless JSON representation."""
    if len(plaintext) < PLAINTEXT_FIXED_LENGTH or len(plaintext) > MAX_PLAINTEXT_LENGTH:
        raise CaptureFormatError("Decrypted capture has an invalid size.")

    try:
        version, captured_at, expected_count, parsed_count, object_count, payload_count = struct.unpack_from(
            ">Iqiiii", plaintext, 0
        )
    except struct.error as exc:
        raise CaptureFormatError("Decrypted capture metadata is truncated.") from exc

    if version != 1:
        raise CaptureFormatError(f"Unsupported decrypted capture payload version: {version}.")
    if parsed_count < 0:
        raise CaptureFormatError("Parsed measurement count cannot be negative.")
    if object_count < 0:
        raise CaptureFormatError("TLV object count cannot be negative.")
    if not 1 <= payload_count <= MAX_PAYLOAD_COUNT:
        raise CaptureFormatError("Invalid stored-list payload count.")

    offset = PLAINTEXT_FIXED_LENGTH
    total_payload_bytes = 0
    payloads_hex: list[str] = []
    for payload_index in range(payload_count):
        raw_length, offset = _read_exact(plaintext, offset, 4, f"payload {payload_index} length")
        (payload_length,) = struct.unpack(">i", raw_length)
        if payload_length < 0:
            raise CaptureFormatError(f"Payload {payload_index} has a negative length.")
        total_payload_bytes += payload_length
        if total_payload_bytes > MAX_RAW_PAYLOAD_BYTES:
            raise CaptureFormatError("Capture exceeds the 2 MiB raw-payload limit.")
        payload, offset = _read_exact(plaintext, offset, payload_length, f"payload {payload_index}")
        payloads_hex.append(payload.hex())

    if offset != len(plaintext):
        raise CaptureFormatError("Unexpected trailing bytes in decrypted capture.")

    expected_measurements = None if expected_count == -1 else expected_count
    if expected_count < 0:
        completeness = "unknown"
    elif expected_measurements == parsed_count:
        completeness = "match"
    else:
        completeness = "mismatch"

    try:
        captured_at_utc = datetime.fromtimestamp(captured_at / 1000, tz=timezone.utc).isoformat()
    except (OverflowError, OSError, ValueError):
        captured_at_utc = None

    return {
        "format": "WPP diagnostic capture",
        "format_version": version,
        "captured_at_epoch_millis": captured_at,
        "captured_at_utc": captured_at_utc,
        "expected_measurement_count": expected_measurements,
        "parsed_measurement_count": parsed_count,
        "tlv_object_count": object_count,
        "completeness": completeness,
        "payload_count": payload_count,
        "total_payload_bytes": total_payload_bytes,
        "payloads_hex": payloads_hex,
    }


def decrypt_wppx(archive: bytes, passphrase: str) -> dict[str, object]:
    """Decrypt and validate WPPX v1 bytes. This lower-level function accepts a passphrase for tests only."""
    if len(archive) >= 4 and archive[:4] == WPPX_MAGIC and len(archive) >= 5 and archive[4] != WPPX_VERSION:
        raise CaptureFormatError(f"Unsupported WPPX archive version: {archive[4]}.")
    if len(archive) < MIN_ARCHIVE_LENGTH:
        raise CaptureFormatError("WPPX archive is truncated or too small.")
    if len(archive) > MAX_ARCHIVE_LENGTH:
        raise CaptureFormatError("WPPX archive exceeds the supported size limit.")
    if archive[: len(WPPX_HEADER)] != WPPX_HEADER:
        raise CaptureFormatError("Not a supported WPPX v1 archive.")
    if len(passphrase) < MIN_PASSWORD_LENGTH:
        raise CaptureFormatError("Passphrase must contain at least 12 characters.")

    salt_start = len(WPPX_HEADER)
    iv_start = salt_start + SALT_LENGTH
    ciphertext_start = HEADER_LENGTH
    salt = archive[salt_start:iv_start]
    iv = archive[iv_start:ciphertext_start]
    associated_data = archive[:ciphertext_start]
    ciphertext = archive[ciphertext_start:]

    password_bytes = bytearray(passphrase.encode("utf-8"))
    derived_key: bytearray | None = None
    plaintext: bytearray | None = None
    try:
        derived_key = bytearray(
            hashlib.pbkdf2_hmac(
                "sha256",
                bytes(password_bytes),
                salt,
                PBKDF2_ITERATIONS,
                dklen=KEY_LENGTH,
            )
        )
        try:
            plaintext = bytearray(AESGCM(bytes(derived_key)).decrypt(iv, ciphertext, associated_data))
        except InvalidTag as exc:
            raise CaptureAuthenticationError(
                "AES-GCM authentication failed. The passphrase may be wrong, or the archive may be damaged."
            ) from exc
        return decode_plaintext(plaintext)
    finally:
        _wipe(password_bytes)
        _wipe(derived_key)
        _wipe(plaintext)


def decrypt_archive(source: Path, destination: Path) -> None:
    """Prompt for the passphrase and create a new JSON file without overwriting existing files."""
    source_path = source.expanduser()
    destination_path = destination.expanduser()

    if not source_path.is_file():
        raise FileNotFoundError(f"Input archive does not exist or is not a file: {source_path}")
    if source_path.resolve() == destination_path.resolve(strict=False):
        raise ValueError("Output path must not be the same as the input archive.")
    if destination_path.exists():
        raise FileExistsError(f"Output already exists; it will not be overwritten: {destination_path}")
    if not destination_path.parent.is_dir():
        raise FileNotFoundError(f"Output directory does not exist: {destination_path.parent}")

    archive_size = source_path.stat().st_size
    if archive_size < MIN_ARCHIVE_LENGTH or archive_size > MAX_ARCHIVE_LENGTH:
        raise CaptureFormatError("Input archive has an invalid size or exceeds the supported limit.")
    archive_bytes = source_path.read_bytes()

    passphrase = getpass.getpass("WPP capture export passphrase: ")
    try:
        result = decrypt_wppx(archive_bytes, passphrase)
    finally:
        # Python strings are immutable; discard the reference as soon as cryptographic processing finishes.
        passphrase = ""
        archive_bytes = b""

    json_text = json.dumps(result, indent=2, ensure_ascii=False) + "\n"
    try:
        # Exclusive creation prevents accidental replacement, including a race after the earlier existence check.
        with destination_path.open("x", encoding="utf-8") as output:
            output.write(json_text)
    except FileExistsError:
        raise FileExistsError(f"Output already exists; it will not be overwritten: {destination_path}") from None

    print(f"Decrypted {result['payload_count']} WPP payloads to: {destination_path}")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("archive", type=Path, help="Encrypted .wppx archive")
    parser.add_argument(
        "-o",
        "--output",
        type=Path,
        help="Output JSON path (default: <archive>.json); existing files are never overwritten",
    )
    args = parser.parse_args()
    output = args.output or args.archive.with_suffix(".json")

    try:
        decrypt_archive(args.archive, output)
    except (CaptureFormatError, CaptureAuthenticationError, FileExistsError, FileNotFoundError, OSError, ValueError) as exc:
        print(f"Error: {exc}", file=sys.stderr)
        return 2
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

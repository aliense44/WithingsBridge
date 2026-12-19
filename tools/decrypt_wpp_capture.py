#!/usr/bin/env python3
"""Decrypt a portable Withings Bridge WPPX v1 capture into a JSON inspection file.

Dependency: pip install cryptography
The passphrase is prompted interactively and is never accepted on the command line.
"""
from __future__ import annotations

import argparse
import getpass
import hashlib
import json
import struct
from pathlib import Path

from cryptography.hazmat.primitives.ciphers.aead import AESGCM

MAGIC = b"WPPX\x01"
SALT_LENGTH = 16
IV_LENGTH = 12
HEADER_LENGTH = len(MAGIC) + SALT_LENGTH + IV_LENGTH
PBKDF2_ITERATIONS = 310_000
KEY_LENGTH = 32


def read_exact(data: bytes, offset: int, length: int) -> tuple[bytes, int]:
    end = offset + length
    if length < 0 or end > len(data):
        raise ValueError("Capture is truncated or contains an invalid length.")
    return data[offset:end], end


def decrypt_capture(source: Path, destination: Path) -> None:
    encrypted = source.read_bytes()
    if len(encrypted) <= HEADER_LENGTH + 16 or encrypted[:len(MAGIC)] != MAGIC:
        raise ValueError("Not a supported WPPX v1 archive.")

    salt = encrypted[len(MAGIC):len(MAGIC) + SALT_LENGTH]
    iv_start = len(MAGIC) + SALT_LENGTH
    iv = encrypted[iv_start:HEADER_LENGTH]
    aad = encrypted[:HEADER_LENGTH]
    ciphertext = encrypted[HEADER_LENGTH:]

    passphrase = getpass.getpass("WPP capture export passphrase: ")
    if len(passphrase) < 12:
        raise ValueError("Passphrase must contain at least 12 characters.")
    key = hashlib.pbkdf2_hmac(
        "sha256", passphrase.encode("utf-8"), salt, PBKDF2_ITERATIONS, dklen=KEY_LENGTH
    )
    plaintext = AESGCM(key).decrypt(iv, ciphertext, aad)

    offset = 0
    (version,), offset = struct.unpack_from(">I", plaintext, offset), offset + 4
    if version != 1:
        raise ValueError(f"Unsupported decrypted payload version: {version}")
    (captured_at,), offset = struct.unpack_from(">q", plaintext, offset), offset + 8
    (expected_count,), offset = struct.unpack_from(">i", plaintext, offset), offset + 4
    (parsed_count,), offset = struct.unpack_from(">i", plaintext, offset), offset + 4
    (object_count,), offset = struct.unpack_from(">i", plaintext, offset), offset + 4
    (payload_count,), offset = struct.unpack_from(">i", plaintext, offset), offset + 4

    if payload_count < 0 or payload_count > 4096:
        raise ValueError("Invalid WPP payload count.")
    payloads: list[str] = []
    total_bytes = 0
    for _ in range(payload_count):
        (length,), offset = struct.unpack_from(">I", plaintext, offset), offset + 4
        payload, offset = read_exact(plaintext, offset, length)
        total_bytes += length
        if total_bytes > 2 * 1024 * 1024:
            raise ValueError("Capture exceeds the supported payload limit.")
        payloads.append(payload.hex())

    if offset != len(plaintext):
        raise ValueError("Unexpected trailing bytes in decrypted capture.")

    result = {
        "format": "WPP diagnostic capture",
        "format_version": version,
        "captured_at_epoch_millis": captured_at,
        "expected_measurement_count": None if expected_count < 0 else expected_count,
        "parsed_measurement_count": parsed_count,
        "tlv_object_count": object_count,
        "payload_count": payload_count,
        "payloads_hex": payloads,
    }
    destination.write_text(json.dumps(result, indent=2), encoding="utf-8")
    print(f"Decrypted {payload_count} WPP payloads to: {destination}")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("archive", type=Path, help="Encrypted .wppx archive")
    parser.add_argument("-o", "--output", type=Path, help="Output JSON path (default: <archive>.json)")
    args = parser.parse_args()
    output = args.output or args.archive.with_suffix(".json")
    decrypt_capture(args.archive, output)


if __name__ == "__main__":
    main()

#!/usr/bin/env python3
"""Verify on-chain mainnet CommitmentLock binary SHA-256 against fiber-scripts checksums.txt."""

from __future__ import annotations

import argparse
import hashlib
import json
import re
import sys
import urllib.request
from pathlib import Path

DEFAULT_CONFIG = (
    Path(__file__).resolve().parents[3] / "fiber" / "config" / "mainnet" / "config.yml"
)
DEFAULT_RPC_URL = "https://mainnet.ckbapp.dev/"
DEFAULT_CHECKSUMS_URL = (
    "https://raw.githubusercontent.com/nervosnetwork/fiber-scripts/main/checksums.txt"
)


def parse_commitment_lock_type_id(config_path: Path) -> dict[str, str]:
    text = config_path.read_text(encoding="utf-8")
    match = re.search(
        r"-\s*name:\s*CommitmentLock\b(?P<block>.*?)(?=\n\s*-\s*name:\s|\nrpc:\s|\Z)",
        text,
        re.DOTALL,
    )
    if not match:
        raise RuntimeError(f"Could not find CommitmentLock section in {config_path}")

    block = match.group("block")
    type_id_match = re.search(
        r"-\s*type_id:\s*\n"
        r"\s*code_hash:\s*(0x[0-9a-fA-F]{64})\s*\n"
        r"\s*hash_type:\s*(type|data|data1|data2)\s*\n"
        r"\s*args:\s*(0x[0-9a-fA-F]+)",
        block,
    )
    if not type_id_match:
        raise RuntimeError(
            f"Could not find CommitmentLock cell_deps type_id script in {config_path}"
        )

    return {
        "code_hash": type_id_match.group(1),
        "hash_type": type_id_match.group(2),
        "args": type_id_match.group(3),
    }


def rpc_call(url: str, method: str, params: list) -> object:
    payload = json.dumps(
        {"jsonrpc": "2.0", "id": 1, "method": method, "params": params}
    ).encode("utf-8")
    req = urllib.request.Request(
        url,
        data=payload,
        headers={"Content-Type": "application/json", "User-Agent": "fiber-studio-check/1.0"},
        method="POST",
    )
    with urllib.request.urlopen(req, timeout=30) as resp:
        data = json.loads(resp.read().decode("utf-8"))
    if "error" in data and data["error"] is not None:
        raise RuntimeError(f"CKB RPC {method} error: {data['error']}")
    return data["result"]


def fetch_expected_sha256(checksums_url: str, target_path: str = "build/release/commitment-lock") -> str:
    req = urllib.request.Request(
        checksums_url,
        headers={"User-Agent": "fiber-studio-check/1.0"},
    )
    with urllib.request.urlopen(req, timeout=30) as resp:
        text = resp.read().decode("utf-8")
    for line in text.splitlines():
        parts = line.strip().split()
        if len(parts) == 2 and parts[1] == target_path:
            return parts[0].lower()
    raise RuntimeError(f"Could not find {target_path} in {checksums_url}")


def main() -> int:
    parser = argparse.ArgumentParser(
        description="Verify mainnet CommitmentLock cell binary against fiber-scripts checksums.txt."
    )
    parser.add_argument(
        "--config",
        type=Path,
        default=DEFAULT_CONFIG,
        help=f"Path to mainnet fiber config.yml (default: {DEFAULT_CONFIG})",
    )
    parser.add_argument(
        "--rpc-url",
        default=DEFAULT_RPC_URL,
        help=f"Mainnet CKB JSON-RPC URL (default: {DEFAULT_RPC_URL})",
    )
    parser.add_argument(
        "--checksums-url",
        default=DEFAULT_CHECKSUMS_URL,
        help=f"URL of fiber-scripts checksums.txt (default: {DEFAULT_CHECKSUMS_URL})",
    )
    args = parser.parse_args()

    type_id = parse_commitment_lock_type_id(args.config)
    result = rpc_call(
        args.rpc_url,
        "get_cells",
        [
            {"script": type_id, "script_type": "type", "with_data": True},
            "asc",
            "0xa",
        ],
    )
    objects = result.get("objects", []) if isinstance(result, dict) else []
    if len(objects) != 1:
        raise RuntimeError(
            f"Expected exactly 1 live cell for CommitmentLock type_id, found {len(objects)}"
        )

    cell = objects[0]
    out_point = cell["out_point"]
    block_hex = cell["block_number"]
    block_dec = int(block_hex, 16)
    output_data = cell.get("output_data")
    if not output_data or not output_data.startswith("0x"):
        raise RuntimeError("Live cell response did not contain hex output_data")

    onchain_sha256 = hashlib.sha256(bytes.fromhex(output_data[2:])).hexdigest()
    expected_sha256 = fetch_expected_sha256(args.checksums_url)
    matched = onchain_sha256 == expected_sha256

    print(f"config: {args.config}")
    print(f"type_id.code_hash: {type_id['code_hash']}")
    print(f"type_id.args:      {type_id['args']}")
    print(f"out_point:         {out_point['tx_hash']}:{int(out_point['index'], 16)} ({out_point['index']})")
    print(f"block_number:      {block_hex} ({block_dec})")
    print(f"data_bytes:        {(len(output_data) - 2) // 2}")
    print(f"onchain_sha256:    {onchain_sha256}")
    print(f"expected_sha256:   {expected_sha256}")
    print(f"RESULT: {'MATCH' if matched else 'MISMATCH'}")
    return 0 if matched else 1


if __name__ == "__main__":
    sys.exit(main())

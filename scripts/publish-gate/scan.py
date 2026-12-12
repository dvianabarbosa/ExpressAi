#!/usr/bin/env python3
"""Scan files against the hashed denylist.

Usage: scripts/publish-gate/scan.py --all-files | --diff origin/main...HEAD
Prints `path:line: denylist hit` and exits 1 on a hit. The matched value is never printed.
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import gate  # noqa: E402

if __name__ == "__main__":
    sys.exit(gate.main_scan(sys.argv[1:]))

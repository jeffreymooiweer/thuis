"""Resolve optional local sounds without changing the distributable defaults."""
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[1]
LOCAL = ROOT / '.local-audio'


def sound_path(name, public=False):
    if name not in ('startup.wav', 'startup_dot.wav'):
        raise ValueError('Unknown startup sound')
    local = LOCAL / 'res/raw' / name
    return local if not public and local.is_file() else ROOT / 'app/src/main/res/raw' / name


def snap_metadata_path(public=False):
    if sound_path('startup_dot.wav', public).is_relative_to(LOCAL):
        return LOCAL / 'startup-snap.json'
    return ROOT / 'tools/startup-snap.json'


def verify_apk_sounds(apk, resource_table, *, public):
    """Match both named Android resources to the WAVs selected for this build."""
    entries = {}
    for name in ('startup.wav', 'startup_dot.wav'):
        stem = re.escape(Path(name).stem)
        match = re.search(r'\braw/' + stem + r'\s*\n\s*\(\) \(file\) (\S+)', resource_table)
        if not match:
            raise SystemExit(f'Missing startup audio resource: {name}')
        entry = match.group(1)
        if apk.read(entry) != sound_path(name, public).read_bytes():
            raise SystemExit(f'Packaged startup audio differs from the selected recording: {name}')
        entries[name] = entry
    return entries

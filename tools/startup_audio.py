"""Resolve optional local sounds without changing the distributable defaults."""
from pathlib import Path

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

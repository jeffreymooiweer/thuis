#!/usr/bin/env python3
"""Acceptance checks for the effective local or bundled startup sounds."""
from array import array
from pathlib import Path
import hashlib
import json
import math
import sys
import wave

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))
from tools.startup_audio import sound_path, snap_metadata_path


def read(path):
    with wave.open(str(path)) as w:
        assert w.getnchannels() == 2 and w.getsampwidth() == 2 and w.getcomptype() == 'NONE'
        rate = w.getframerate()
        samples = array('h', w.readframes(w.getnframes()))
    if sys.byteorder != 'little':
        samples.byteswap()
    return rate, samples


checks = []
meta = json.loads(snap_metadata_path().read_text())
dot = sound_path('startup_dot.wav')
assert hashlib.sha256(dot.read_bytes()).hexdigest() == meta['outputSha256']
rate, samples = read(dot)
duration = len(samples) / (2 * rate)
assert abs(duration - meta['durationSeconds']) < 1 / rate
assert duration < 1.2 and len(samples) * 2 < 1024 * 1024
checks.append('Stereo PCM click is complete, under 1.2 seconds and below the SoundPool sample budget')
peaks = [max(abs(samples[i]), abs(samples[i+1])) for i in range(0, len(samples), 2)]
onset = next(i for i, v in enumerate(peaks) if v > 33) / rate
assert 0 <= onset < .01
assert .75 < max(peaks) / 32768 < .8 and samples[0] == samples[1] == 0
assert max(peaks[-round(rate * .01):]) < 4
checks.append('No leading padding, no clipping, zero start and quiet natural tail')
rate_reveal, reveal = read(sound_path('startup.wav'))
mix_rate = 48000
peak_mix = 0
for frame in range(round(4.2 * mix_rate)):
    t = frame / mix_rate
    for channel in range(2):
        ri = int(t * rate_reveal) * 2 + channel
        di = int((t-2) * rate) * 2 + channel
        value = (reveal[ri] if ri < len(reveal) else 0)
        if t >= 2 and di < len(samples):
            value += samples[di]
        peak_mix = max(peak_mix, abs(value / 32768 * .6))
assert peak_mix < .9
checks.append('Reveal plus snap at the production 2-second cue and 0.6 volume do not clip')
result = {'checks': checks, 'passed': len(checks), 'durationSeconds': duration,
          'onsetSeconds': onset, 'combinedPeak': peak_mix}
out = ROOT / 'test-results/intro-dev5';out.mkdir(parents=True, exist_ok=True)
(out / 'audio-results.json').write_text(json.dumps(result, indent=2))
print(json.dumps(result, indent=2))

#!/usr/bin/env python3
"""Original Thuis reveal sound. Deterministic stereo PCM, no samples/dependencies.

Both the reveal and dot click are synthesized from oscillators and seeded noise.
No third-party audio samples are distributed.
Run from any directory; outputs are bundled Android resources.
"""
from array import array
from pathlib import Path
import json
import math
import random
import sys
import wave

RATE = 44100
TAU = math.tau
OUT = Path(__file__).resolve().parents[1] / 'app/src/main/res/raw'


def bed(seconds):
    return [array('d', [0.0]) * round(seconds * RATE) for _ in range(2)]


def place(dest, source, offset=0, gain=1, pan=0):
    start = round(offset * RATE)
    left = math.sqrt((1 - pan) / 2)
    right = math.sqrt((1 + pan) / 2)
    for i, value in enumerate(source):
        if start + i >= len(dest[0]):
            break
        dest[0][start + i] += gain * left * value
        dest[1][start + i] += gain * right * value


def reveal():
    dest = bed(2.4)
    rng = random.Random(418)
    # Soft rising air with a warm, low impact under the emerging letters.
    air = array('d')
    low = 0
    for i in range(round(1.4 * RATE)):
        t = i / RATE
        low += .12 * (rng.uniform(-1, 1) - low)
        envelope = math.sin(math.pi * t / 1.4) ** 2
        air.append(.17 * low * envelope)
    place(dest, air, .04)
    impact = [math.sin(TAU * (48 * (i / RATE) + 2.5 * (1 - math.exp(-8 * i / RATE))))
              * (1 - math.exp(-40 * i / RATE)) * math.exp(-4.3 * i / RATE)
              for i in range(round(1.4 * RATE))]
    place(dest, impact, .28, .42)
    # D major add9: staggered entrances widen into a cinematic chord.
    for hz, onset, gain, pan in [(73.416, .12, .23, 0), (110, .24, .15, -.3),
                                (146.832, .34, .16, .28), (185, .45, .12, -.5),
                                (220, .56, .09, .5), (329.63, .68, .07, .1)]:
        tone = array('d')
        duration = 2.2 - onset
        for i in range(round(duration * RATE)):
            t = i / RATE
            attack = 1 - math.exp(-t / .12)
            tail = min(1, (duration - t) / .7)
            envelope = attack * tail * math.exp(-t * .8)
            signal = (math.sin(TAU * hz * t) + .24 * math.sin(TAU * hz * 2 * t)
                      + .11 * math.sin(TAU * hz * 3.002 * t))
            tone.append(signal * envelope)
        place(dest, tone, onset, gain, pan)
        place(dest, tone, onset + .13, gain * .23, -pan)
    return dest


def save(name, channels):
    count = len(channels[0])
    peak = max(abs(value) for channel in channels for value in channel)
    scale = .78 / peak
    pcm = array('h')
    energy = 0
    for i in range(count):
        fade = min(1, i / (RATE * .001), (count - 1 - i) / (RATE * .06))
        for channel in channels:
            value = channel[i] * scale * fade
            energy += value * value
            pcm.append(round(value * 32767))
    if sys.byteorder != 'little':
        pcm.byteswap()
    OUT.mkdir(parents=True, exist_ok=True)
    with wave.open(str(OUT / name), 'wb') as f:
        f.setnchannels(2)
        f.setsampwidth(2)
        f.setframerate(RATE)
        f.writeframes(pcm.tobytes())
    return {'name': name, 'seconds': count / RATE, 'peak': .78,
            'rmsDb': round(20 * math.log10(math.sqrt(energy / (2 * count))), 1),
            'decodedBytes': len(pcm) * 2}



def dot_click():
    channels = bed(1.08)
    rng = random.Random(7319)
    source = []
    previous = 0.0
    for i in range(round(.12 * RATE)):
        t = i / RATE
        noise = rng.uniform(-1, 1)
        high = noise - previous
        previous = noise
        attack = min(1, t / .0009)
        sample = attack * (high * math.exp(-t * 230) * .72 + math.sin(TAU * 1650 * t) * math.exp(-t * 95) * .36 + math.sin(TAU * 320 * t) * math.exp(-t * 80) * .25)
        source.append(sample)
    place(channels, source)
    for delay, gain, pan in [(0.047,.19,-.6),(.089,.13,.6),(.143,.08,-.3),(.224,.045,.4),(.337,.022,-.5),(.490,.012,.5)]:
        place(channels, source, delay, gain, pan)
    return channels

if __name__ == '__main__':
    results = [save('startup.wav', reveal()), save('startup_dot.wav', dot_click())]
    import hashlib
    metadata = {'generator': 'tools/generate-startup-audio.py', 'license': 'MIT', 'durationSeconds': results[1]['seconds'], 'rate': RATE, 'channels': 2, 'outputSha256': hashlib.sha256((OUT/'startup_dot.wav').read_bytes()).hexdigest(), 'processing': 'Original synthesized click with short stereo reflections; no sampled audio.'}
    (OUT.parents[4]/'tools/startup-snap.json').write_text(json.dumps(metadata, indent=2)+'\n')
    print(json.dumps(results, indent=2))

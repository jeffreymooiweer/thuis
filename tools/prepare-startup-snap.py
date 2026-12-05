#!/usr/bin/env python3
"""Trim a supplied PCM16 click, retaining its original sound and natural decay.

Usage: python3 tools/prepare-startup-snap.py path/to/reference.wav
The input file is left unchanged. No reverb, synthesis or resampling is added.
The prepared sound is saved in .local-audio, outside the public source tree.
"""
from array import array
from pathlib import Path
import argparse
import hashlib
import json
import sys
import wave

ROOT = Path(__file__).resolve().parents[1]


def prepare(source):
    with wave.open(str(source)) as w:
        if w.getsampwidth() != 2 or w.getcomptype() != 'NONE' or w.getnchannels() not in (1, 2):
            raise ValueError('Expected mono or stereo uncompressed 16-bit PCM.')
        rate, channels = w.getframerate(), w.getnchannels()
        samples = array('h', w.readframes(w.getnframes()))
    if sys.byteorder != 'little':
        samples.byteswap()
    peaks = [max(abs(v) for v in samples[i:i+channels]) for i in range(0, len(samples), channels)]
    audible = [i for i, v in enumerate(peaks) if v >= 33]  # about -60 dBFS
    if not audible:
        raise ValueError('No audible click found.')
    # Four milliseconds before the attack; preserve the entire quantized decay.
    start = max(0, audible[0] - round(rate * .004))
    end = min(len(peaks), max(i for i, v in enumerate(peaks) if v > 0) + round(rate * .02) + 1)
    frames = end - start
    if frames / rate > 3:
        raise ValueError('This tool expects one short click, not a long recording.')
    gain = .78 * 32767 / max(peaks[start:end])
    pcm = array('h')
    for i in range(frames):
        # Tiny boundary fades affect only the quiet lead-in and tail.
        fade = min(1, i / max(1, round(rate * .0005)), (frames - 1 - i) / max(1, round(rate * .01)))
        for ch in range(channels):
            pcm.append(round(samples[(start + i) * channels + ch] * gain * fade))
    if sys.byteorder != 'little':
        pcm.byteswap()
    dest = ROOT / '.local-audio/res/raw/startup_dot.wav'
    dest.parent.mkdir(parents=True, exist_ok=True)
    with wave.open(str(dest), 'wb') as w:
        w.setnchannels(channels)
        w.setsampwidth(2)
        w.setframerate(rate)
        w.writeframes(pcm.tobytes())
    result = {'sourceName': source.name, 'sourceSha256': hashlib.sha256(source.read_bytes()).hexdigest(),
              'startFrame': start, 'endFrame': end, 'rate': rate, 'channels': channels,
              'durationSeconds': frames / rate, 'linearGain': gain,
              'outputSha256': hashlib.sha256(dest.read_bytes()).hexdigest(),
              'processing': 'Silence trim, uniform gain, 0.5 ms / 10 ms boundary fades; no added echo.'}
    (ROOT / '.local-audio/startup-snap.json').write_text(json.dumps(result, indent=2) + '\n')
    return result


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('source', type=Path)
    print(json.dumps(prepare(parser.parse_args().source), indent=2))

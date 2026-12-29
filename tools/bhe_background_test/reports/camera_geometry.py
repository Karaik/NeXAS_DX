"""Project the sampled CMeka anchor onto the physical 4:3 view.

The camera's culling rectangle is square. The visible vertical extent is only
three quarters of that span. A visible anchor does not imply an unobstructed sprite.
"""
from collections import Counter

from bhe_background_test.stage import require


def frame(sample):
    x, y, z = (sample[key] for key in ('x', 'y', 'height'))
    left, top, right, bottom = sample['viewport']
    width, cy = right - left, (top + bottom) // 2
    sx, sy, _, requested = sample['axes']
    require(width > 0 and bottom > top and sx == sy and sy > 0, 'Invalid camera sample')
    first, last = sample['limits']
    half = 76800 // sy
    anchor = y - z
    # 4465B0 returns immediately on a north clamp. For a map shorter than
    # the view the two bounds cross, so max(lo, min(hi, y)) is not equivalent.
    wanted = requested + 300
    native = first + half if wanted - half < first else min(last - half, wanted)
    screen_y = 300 + 800 * (anchor - cy) / width
    without_guard = 300 + 800 * (anchor - native) / width
    return dict(tick=sample['tick'], height=z, scale=sy, width=width, native=native, actual=cy,
                anchor=anchor, inside=left <= x < right and 0 <= screen_y < 600,
                screenY=round(screen_y, 2), uncorrectedY=round(without_guard, 2))


def summarize(samples):
    frames = [frame(row) for row in samples]
    settled = Counter((item['scale'], item['width']) for item, raw in zip(frames, samples, strict=True)
                      if raw.get('temporary', 0) <= 0 and item['scale'] == raw['target']
                      and abs(item['width'] - 204800 / item['scale']) <= 2)
    airborne = [s for s in frames if s['height'] >= 100]
    # The scene can already carry next tick's target while this tick's visible
    # rectangle still uses the previous scale. Such frames prove visibility,
    # but must not be attributed to the air switch.
    aligned = [s for s in frames if s['height'] > 0 and abs(204800 / s['scale'] - s['width']) <= 2]
    corrections = [s for s in aligned if s['native'] != s['actual']]
    recovered = [s for s in corrections if s['inside'] and not 0 <= s['uncorrectedY'] < 600]
    return dict(settled=[dict(scale=k[0], width=k[1], samples=count) for k, count in settled.most_common()],
                highSamples=len(airborne), highInside=sum(s['inside'] for s in airborne),
                alignedAir=len(aligned), closeupAir=sum(s['scale'] > 320 for s in aligned),
                peak=max(airborne, key=lambda s: s['height'], default=None), adjusted=len(corrections),
                highAdjusted=sum(s['height'] >= 100 for s in corrections),
                recovered=len(recovered), highRecovered=sum(s['height'] >= 100 for s in recovered),
                example=max(recovered or corrections,
                    key=lambda s: abs(s['actual'] - s['native']), default=None))

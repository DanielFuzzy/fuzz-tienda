"""Cuts one cymbal out of one photo, or a pair of hi-hats that overlap ("cut.py pair").

Reads the photo from standard input and writes JSON.

A process of its own for every photo: the model needs about 3 GB, and only the end of a process
surely gives them back.
"""

import base64
import json
import os
import sys

import cv2
import numpy as np

MODEL = os.environ.get("CUTOUT_MODEL", "/model/birefnet.onnx")
SIDE = 1024
MEAN = np.array([0.485, 0.456, 0.406], np.float32)
DEVIATION = np.array([0.229, 0.224, 0.225], np.float32)
PREVIEW = 900


class Unusable(Exception):
    """The photo is the problem. Trying again would not help."""


def subject(photo):
    """How much each pixel belongs to the subject, from 0 to 1."""
    # Otherwise it reports its use to Microsoft. It has to be set before the import.
    os.environ["ORT_DISABLE_TELEMETRY"] = "1"
    import onnxruntime

    options = onnxruntime.SessionOptions()
    options.enable_cpu_mem_arena = False
    options.intra_op_num_threads = int(os.environ.get("CUTOUT_THREADS", "0"))
    session = onnxruntime.InferenceSession(MODEL, options, providers=["CPUExecutionProvider"])
    small = cv2.resize(photo, (SIDE, SIDE), interpolation=cv2.INTER_AREA)[:, :, ::-1]
    scaled = (small.astype(np.float32) / 255 - MEAN) / DEVIATION
    raw = session.run(None, {session.get_inputs()[0].name: scaled.transpose(2, 0, 1)[None]})[-1]
    mask = 1 / (1 + np.exp(-raw[0, 0].astype(np.float32)))
    height, width = photo.shape[:2]
    return np.clip(cv2.resize(mask, (width, height), interpolation=cv2.INTER_CUBIC), 0, 1)


def distances(ellipse, x, y):
    """Roughly how many pixels points lie outside an ellipse, and the angle at which they lie."""
    (cx, cy), (a, b), turn = ellipse
    turn = np.deg2rad(turn)
    x, y = x - cx, y - cy
    u, v = x * np.cos(turn) + y * np.sin(turn), -x * np.sin(turn) + y * np.cos(turn)
    return (np.hypot(u / (a / 2), v / (b / 2)) - 1) * min(a, b) / 2, np.arctan2(v / b, u / a)


def outline(mask, share=1.0):
    """The points around whatever is large compared to the largest thing that was found, without those on the border of the photo."""
    height, width = mask.shape
    outlines, _ = cv2.findContours(
        (mask > 0.5).astype(np.uint8), cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_NONE
    )
    if not outlines:
        return np.empty((0, 2), np.float32)
    largest = max(cv2.contourArea(each) for each in outlines)
    points = np.concatenate(
        [each[:, 0] for each in outlines if cv2.contourArea(each) >= share * largest]
    ).astype(np.float32)
    # The border of the photo is no outline of the cymbal.
    inside = (
        (points[:, 0] > 2)
        & (points[:, 1] > 2)
        & (points[:, 0] < width - 3)
        & (points[:, 1] < height - 3)
    )
    return points[inside]


def tolerance(width, height):
    return max(1.5, 0.0025 * min(height, width))


def fit(points, width, height, tries=1500):
    """The ellipse that most of the points lie on, or None.

    A stand or anything else that sticks out does not disturb it.
    """
    if len(points) < 100:
        return None
    near = tolerance(width, height)
    random = np.random.default_rng(1)
    best, most = None, 0
    for _ in range(tries):
        ellipse = cv2.fitEllipseDirect(points[random.choice(len(points), 6, replace=False)])
        if not plausible(ellipse, width, height):
            continue
        close = np.count_nonzero(np.abs(distances(ellipse, *points.T)[0]) < near)
        if close > most:
            best, most = ellipse, close
    if best is None:
        return None
    for _ in range(5):
        kept = points[np.abs(distances(best, *points.T)[0]) < near]
        if len(kept) < 100:
            return None
        best = cv2.fitEllipseDirect(kept)
    return best if plausible(best, width, height) else None


def in_sight(ellipse, points, near):
    """Which of 180 equal pieces of the rim the outline follows."""
    away, angles = distances(ellipse, *points.T)
    seen = ((angles[np.abs(away) < near] + np.pi) / (2 * np.pi) * 180).astype(int) % 180
    return np.isin(np.arange(180), seen)


def along(ellipse, offset=0.0):
    """The middle of each of the 180 pieces, some pixels outside the rim."""
    (cx, cy), (a, b), turn = ellipse
    turn = np.deg2rad(turn)
    angles = (np.arange(180) + 0.5) / 180 * 2 * np.pi - np.pi
    u, v = (a / 2 + offset) * np.cos(angles), (b / 2 + offset) * np.sin(angles)
    return cx + u * np.cos(turn) - v * np.sin(turn), cy + u * np.sin(turn) + v * np.cos(turn)


def rim(mask):
    """The rim of a whole cymbal as an ellipse, and the share of it that is in sight.

    Returns None for a close-up.
    """
    height, width = mask.shape
    points = outline(mask)
    best = fit(points, width, height)
    if best is None:
        return None
    return best, np.count_nonzero(in_sight(best, points, tolerance(width, height))) / 180


def edge_along(photo, ellipse, other):
    """How clearly the photo shows this rim where it crosses the other cymbal."""
    grey = cv2.GaussianBlur(cv2.cvtColor(photo, cv2.COLOR_BGR2GRAY), (0, 0), 1).astype(np.float32)
    reach = max(3.0, 0.006 * max(ellipse[1]))
    crossing = distances(other, *along(ellipse))[0] < -2 * reach
    if np.count_nonzero(crossing) < 5:
        return None

    def values(offset):
        x, y = along(ellipse, offset)
        return cv2.remap(
            grey,
            x[crossing].astype(np.float32)[None],
            y[crossing].astype(np.float32)[None],
            cv2.INTER_LINEAR,
        )[0]

    # The rim is a line, so the change is measured across it and at the same place all along.
    return max(
        float(np.median(np.abs(values(shift + reach / 2) - values(shift - reach / 2))))
        for shift in np.linspace(-reach / 2, reach / 2, 5)
    )


def two_rims(photo, mask):
    """Both rims of a pair, the front one first, and whether the photo shows which one that is."""
    height, width = mask.shape
    points = outline(mask, 0.3)
    near = tolerance(width, height)
    first = fit(points, width, height, 4000)
    second = None
    if first is not None:
        rest = points[np.abs(distances(first, *points.T)[0]) > 3 * near]
        second = fit(rest, width, height, 4000)
    if second is None:
        raise Unusable("Two cymbals side by side were not found in this photo")
    sizes = max(first[1]), max(second[1])
    apart = np.hypot(first[0][0] - second[0][0], first[0][1] - second[0][1])
    if min(sizes) < 0.7 * max(sizes) or not 0.25 * max(sizes) < apart < 0.6 * sum(sizes):
        raise Unusable("Two cymbals side by side were not found in this photo")
    clear = [edge_along(photo, first, second), edge_along(photo, second, first)]
    if None in clear:
        return first, second, False
    if clear[1] > clear[0]:
        first, second, clear = second, first, clear[::-1]
    return first, second, clear[0] > 4 and clear[0] > 1.5 * clear[1]


def plausible(ellipse, width, height):
    (cx, cy), axes, _ = ellipse
    if not np.all(np.isfinite([cx, cy, *axes])):
        return False
    slack = 0.03 * max(width, height)
    reach = max(axes) / 2
    return (
        min(axes) > 0.3 * min(width, height)
        and min(axes) > 0.4 * max(axes)
        and max(axes) < 1.1 * max(width, height)
        and -slack < cx - reach * 0.9
        and cx + reach * 0.9 < width + slack
        and -slack < cy - reach * 0.9
        and cy + reach * 0.9 < height + slack
    )


def hole(photo, ellipse):
    """The hole in the middle, if something dark is behind it: a mask from 0 to 1, or None."""
    (cx, cy), axes, _ = ellipse
    size = max(axes)
    height, width = photo.shape[:2]
    left, top = max(0, int(cx - 0.2 * size)), max(0, int(cy - 0.2 * size))
    right, bottom = min(width, int(cx + 0.2 * size)), min(height, int(cy + 0.2 * size))
    grey = cv2.cvtColor(photo[top:bottom, left:right], cv2.COLOR_BGR2GRAY)
    count, parts, facts, _ = cv2.connectedComponentsWithStats((grey < 45).astype(np.uint8))
    found = []
    for part in range(1, count):
        _, _, w, h, area = facts[part]
        if (
            0.012 * size < max(w, h) < 0.05 * size
            and min(w, h) > 0.5 * max(w, h)
            and area > 0.65 * w * h
        ):
            found.append((area, part))
    if not found:
        return None
    result = np.zeros((height, width), np.float32)
    result[top:bottom, left:right] = parts == max(found)[1]
    return cv2.GaussianBlur(cv2.dilate(result, np.ones((3, 3))), (0, 0), 0.7)


def fingerprint(photo):
    """Similar pictures have fingerprints that differ in few bits."""
    small = cv2.resize(
        cv2.cvtColor(photo, cv2.COLOR_BGR2GRAY), (9, 8), interpolation=cv2.INTER_AREA
    ).astype(int)
    bits = (small[:, 1:] > small[:, :-1]).ravel()
    return f"{int(''.join('1' if bit else '0' for bit in bits), 2):016x}"


def preview(photo, mask):
    scale = min(1, PREVIEW / max(photo.shape[:2]))
    size = (round(photo.shape[1] * scale), round(photo.shape[0] * scale))
    small = cv2.resize(photo, size, interpolation=cv2.INTER_AREA)
    alpha = cv2.resize(mask, size, interpolation=cv2.INTER_AREA)
    return encode(".webp", np.dstack([small, alpha]), [cv2.IMWRITE_WEBP_QUALITY, 85])


def encode(kind, picture, options=()):
    done, content = cv2.imencode(kind, picture, list(options))
    if not done:
        raise RuntimeError("Could not write the result")
    return base64.b64encode(content.tobytes()).decode()


def away_from(ellipse, shape):
    rows, columns = np.mgrid[: shape[0], : shape[1]].astype(np.float32)
    return distances(ellipse, columns, rows)[0]


def cut(photo, mask, pair=False):
    """Everything that follows once the subject is known. The colours of the photo never change."""
    rims, parts, facts = [], None, {}
    if pair:
        front, back, sure = two_rims(photo, mask)
        rims = [front, back]
        points, near = outline(mask, 0.3), tolerance(*mask.shape)
        shares = []
        for this, other in ((front, back), (back, front)):
            alone = distances(other, *along(this))[0] > near
            shares.append(np.count_nonzero(in_sight(this, points, near) & alone) / max(1, alone.sum()))
        facts["rimInSight"] = round(float(min(shares)), 3)
        facts["sizeRatio"] = round(max(back[1]) / max(front[1]), 3)
    else:
        found = rim(mask)
        if found:
            rims = [found[0]]
            facts["rimInSight"] = round(found[1], 3)
    middles = []
    if rims:
        away = [away_from(each, mask.shape) for each in rims]
        # Only what lies outside every rim goes, such as the stand. Nicks are inside and stay as cut.
        found_before = max(1, np.count_nonzero(mask > 0.5))
        mask = mask * np.clip(2 - np.minimum.reduce(away), 0, 1)
        facts["leftOut"] = round(1 - np.count_nonzero(mask > 0.5) / found_before, 3)
        for number, each in enumerate(rims):
            covered = number == 1 and distances(rims[0], *each[0])[0] < 0.05 * max(each[1])
            if not covered:
                middles.append(hole(photo, each))
        for middle in middles:
            if middle is not None:
                mask = mask * (1 - middle)
        if pair and sure:
            # Which visible pixels belong to which cymbal. Nothing is made up for the hidden part.
            belongs = np.where(away[0] < 0.5, 255, 128)
            parts = np.where(mask > 0.5, belongs, 0).astype(np.uint8)
    grey = (mask * 255).round().astype(np.uint8)
    solid = grey > 127
    edge = max(1, np.count_nonzero(cv2.Canny(solid.astype(np.uint8) * 255, 50, 150)))
    unsure = np.count_nonzero((grey > 25) & (grey < 230))
    left, top, across, down = cv2.boundingRect(solid.astype(np.uint8))
    light = cv2.cvtColor(photo, cv2.COLOR_BGR2GRAY)[solid]
    return {
        "width": photo.shape[1],
        "height": photo.shape[0],
        "subjectShare": round(np.count_nonzero(solid) / grey.size, 4),
        "rimInSight": facts.get("rimInSight"),
        "roundness": round(min(min(each[1]) / max(each[1]) for each in rims), 3) if rims else None,
        "holeFound": bool(middles) and all(each is not None for each in middles),
        "edgeWidth": round(unsure / edge / (max(grey.shape) / SIDE), 2),
        "fingerprint": fingerprint(photo),
        # Pixels of the photo. The long axis of the rim is the diameter, however it is turned.
        "rimDiameter": round(float(max(rims[0][1])), 1) if rims else None,
        "subjectWidth": across,
        "subjectHeight": down,
        "brightness": round(float(np.median(light)) / 255, 3) if light.size else None,
        "pair": pair,
        "sizeRatio": facts.get("sizeRatio"),
        # Much more than a stand is probably a second cymbal.
        "leftOut": facts.get("leftOut"),
        "mask": encode(".png", grey),
        "parts": encode(".png", parts) if parts is not None else None,
        "preview": preview(photo, grey),
    }


def main():
    content = np.frombuffer(sys.stdin.buffer.read(), np.uint8)
    photo = cv2.imdecode(content, cv2.IMREAD_COLOR) if content.size else None
    if photo is None:
        raise Unusable("The picture can't be read")
    if min(photo.shape[:2]) < 200:
        raise Unusable("The picture is too small")
    json.dump(cut(photo, subject(photo), sys.argv[1:] == ["pair"]), sys.stdout)


if __name__ == "__main__":
    try:
        main()
    except Unusable as problem:
        print(problem, file=sys.stderr)
        sys.exit(3)

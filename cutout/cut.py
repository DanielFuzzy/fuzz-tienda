"""Cuts one cymbal out of one photo. Reads the photo from standard input and writes JSON.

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


def rim(mask):
    """The rim of a whole cymbal as an ellipse, and the share of it that is in sight.

    A stand or anything else that sticks out does not disturb it. Returns None for a close-up.
    """
    height, width = mask.shape
    outlines, _ = cv2.findContours(
        (mask > 0.5).astype(np.uint8), cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_NONE
    )
    if not outlines:
        return None
    points = max(outlines, key=cv2.contourArea)[:, 0].astype(np.float32)
    # The border of the photo is no outline of the cymbal.
    inside = (
        (points[:, 0] > 2)
        & (points[:, 1] > 2)
        & (points[:, 0] < width - 3)
        & (points[:, 1] < height - 3)
    )
    points = points[inside]
    if len(points) < 100:
        return None
    near = max(1.5, 0.0025 * min(height, width))
    random = np.random.default_rng(1)
    best, most = None, 0
    for _ in range(1500):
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
    if not plausible(best, width, height):
        return None
    away, angles = distances(best, *points.T)
    seen = np.unique(((angles[np.abs(away) < near] + np.pi) / (2 * np.pi) * 180).astype(int) % 180)
    return best, len(seen) / 180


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


def cut(photo, mask):
    """Everything that follows once the subject is known. The colours of the photo never change."""
    found = rim(mask)
    middle = None
    if found:
        ellipse, _ = found
        height, width = mask.shape
        rows, columns = np.mgrid[:height, :width].astype(np.float32)
        away, _ = distances(ellipse, columns, rows)
        # Only what lies outside the rim goes, such as the stand. Nicks are inside and stay as cut.
        mask = mask * np.clip(2 - away, 0, 1)
        middle = hole(photo, ellipse)
        if middle is not None:
            mask = mask * (1 - middle)
    grey = (mask * 255).round().astype(np.uint8)
    edge = max(1, np.count_nonzero(cv2.Canny((grey > 127).astype(np.uint8) * 255, 50, 150)))
    unsure = np.count_nonzero((grey > 25) & (grey < 230))
    return {
        "width": photo.shape[1],
        "height": photo.shape[0],
        "subjectShare": round(np.count_nonzero(grey > 127) / grey.size, 4),
        "rimInSight": round(found[1], 3) if found else None,
        "roundness": round(min(found[0][1]) / max(found[0][1]), 3) if found else None,
        "holeFound": middle is not None,
        "edgeWidth": round(unsure / edge / (max(grey.shape) / SIDE), 2),
        "fingerprint": fingerprint(photo),
        "mask": encode(".png", grey),
        "preview": preview(photo, grey),
    }


def main():
    content = np.frombuffer(sys.stdin.buffer.read(), np.uint8)
    photo = cv2.imdecode(content, cv2.IMREAD_COLOR) if content.size else None
    if photo is None:
        raise Unusable("The picture can't be read")
    if min(photo.shape[:2]) < 200:
        raise Unusable("The picture is too small")
    json.dump(cut(photo, subject(photo)), sys.stdout)


if __name__ == "__main__":
    try:
        main()
    except Unusable as problem:
        print(problem, file=sys.stderr)
        sys.exit(3)

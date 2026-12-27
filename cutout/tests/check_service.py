"""Sends the five reference photos to a running service, with the real model.

Usage: python check_service.py ADDRESS TOKEN [VIEW...]
"""

import base64
import json
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path

import cv2
import numpy as np
from test_cut import Pair

PHOTOS = Path(__file__).parent / "photos"
WHOLE = {"front", "isometric", "back"}
# A piece of rim with a nick, as x, y. The metal ends at the nick, and what lies beyond is cut away.
NICKS = {"detail-edge": ((553, 725), (560, 760)), "detail-surface": ((470, 530), (462, 570))}


def send(address, token, content, pair=False):
    request = urllib.request.Request(
        address + "/cut-out" + ("?pair=true" if pair else ""), content, {"Authorization": "Bearer " + token}
    )
    with urllib.request.urlopen(request, timeout=400) as response:
        return json.load(response)


def refused(address, token, content):
    try:
        send(address, token, content)
    except urllib.error.HTTPError as problem:
        return problem.code
    return 200


def main():
    address, token, *views = sys.argv[1:]
    assert refused(address, "wrong", b"x") == 401
    assert refused(address, token, b"no picture") == 422
    for view in views or [*sorted(WHOLE), *NICKS]:
        content = (PHOTOS / f"meinl-hcs-ride-{view}.jpeg").read_bytes()
        start = time.monotonic()
        result = send(address, token, content)
        seconds = time.monotonic() - start
        mask = cv2.imdecode(np.frombuffer(base64.b64decode(result["mask"]), np.uint8), 0)
        facts = {key: value for key, value in result.items() if key not in ("mask", "preview", "parts")}
        print(view, round(seconds, 1), "s", facts, flush=True)
        assert mask.shape == (result["height"], result["width"])
        assert (result["rimInSight"] is not None) == (view in WHOLE)
        assert result["holeFound"] == (view in WHOLE)
        if view in WHOLE:
            assert result["rimInSight"] > 0.85
            assert mask[-40:].max() == 0, "the stand is still there"
            assert (result["roundness"] < 0.93) == (view == "isometric")
        else:
            (x, y), (away_x, away_y) = NICKS[view]
            assert mask[y, x] == 255 and mask[away_y, away_x] == 0
    result = send(address, token, cv2.imencode(".png", Pair().photo()[0])[1].tobytes(), pair=True)
    parts = cv2.imdecode(np.frombuffer(base64.b64decode(result["parts"]), np.uint8), 0)
    assert result["pair"] and abs(result["rimDiameter"] - 576) < 8
    assert (parts[440, 200], parts[470, 1080]) == (128, 255), "the right one is in front"
    print("All as expected")


if __name__ == "__main__":
    main()

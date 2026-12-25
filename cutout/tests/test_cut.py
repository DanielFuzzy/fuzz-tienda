"""The rules that need no model. Run with: python -m unittest discover tests"""

import base64
import sys
import unittest
from pathlib import Path

import cv2
import numpy as np

sys.path.insert(0, str(Path(__file__).parents[1]))
import cut  # noqa: E402


def decoded(result, name):
    return cv2.imdecode(
        np.frombuffer(base64.b64decode(result[name]), np.uint8), cv2.IMREAD_UNCHANGED
    )


class WholeCymbal(unittest.TestCase):
    def setUp(self):
        self.photo = np.full((1000, 1000, 3), 200, np.uint8)
        cv2.circle(self.photo, (500, 480), 400, (90, 170, 190), -1)
        cv2.circle(self.photo, (500, 480), 10, (5, 5, 5), -1)
        self.mask = np.zeros((1000, 1000), np.float32)
        cv2.circle(self.mask, (500, 480), 400, 1, -1)

    def test_stand_goes_and_nick_stays(self):
        cv2.rectangle(self.mask, (450, 860), (550, 999), 1, -1)  # the stand
        cv2.circle(self.mask, (900, 480), 9, 0, -1)  # a nick in the rim
        result = cut.cut(self.photo, self.mask)
        mask = decoded(result, "mask")
        self.assertEqual(0, mask[890:].max())
        self.assertEqual(0, mask[480, 895])
        self.assertEqual(255, mask[480, 885])
        self.assertGreater(result["roundness"], 0.99)
        self.assertTrue(0.85 < result["rimInSight"] < 0.97, result["rimInSight"])

    def test_background_shows_through_the_hole(self):
        result = cut.cut(self.photo, self.mask)
        self.assertTrue(result["holeFound"])
        self.assertEqual(0, decoded(result, "mask")[480, 500])

    def test_a_hole_that_is_not_dark_is_reported(self):
        self.photo[self.photo.max(axis=2) < 50] = 200
        result = cut.cut(self.photo, self.mask)
        self.assertFalse(result["holeFound"])
        self.assertEqual(255, decoded(result, "mask")[480, 500])


class CloseUp(unittest.TestCase):
    def test_has_no_rim_and_keeps_the_mask(self):
        photo = np.full((1000, 1000, 3), 30, np.uint8)
        mask = np.zeros((1000, 1000), np.float32)
        cv2.circle(mask, (0, 0), 900, 1, -1)
        result = cut.cut(photo, mask)
        self.assertIsNone(result["rimInSight"])
        self.assertIsNone(result["roundness"])
        np.testing.assert_array_equal(mask * 255, decoded(result, "mask"))

    def test_an_empty_mask_is_no_error(self):
        photo = np.zeros((300, 300, 3), np.uint8)
        self.assertEqual(0, cut.cut(photo, np.zeros((300, 300), np.float32))["subjectShare"])


class Fingerprint(unittest.TestCase):
    def test_survives_a_smaller_copy_and_tells_views_apart(self):
        photos = Path(__file__).parent / "photos"
        front = cv2.imread(str(photos / "meinl-hcs-ride-front.jpeg"))
        back = cv2.imread(str(photos / "meinl-hcs-ride-back.jpeg"))

        def differing(a, b):
            return (int(cut.fingerprint(a), 16) ^ int(cut.fingerprint(b), 16)).__format__("b").count("1")

        self.assertLessEqual(differing(front, cv2.resize(front, (700, 700))), 6)
        self.assertGreater(differing(front, back), 6)


if __name__ == "__main__":
    unittest.main()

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
        self.assertLess(result["leftOut"], 0.05)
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


class Pair(unittest.TestCase):
    """Two real cymbals of the reference photo on a plain wall, one partly behind the other."""

    def photo(self, front_first=False, smaller=1.0):
        source = cv2.imread(str(Path(__file__).parent / "photos" / "meinl-hcs-ride-front.jpeg"))
        middle, radius = self.found(source)
        photo = np.full((900, 1300, 3), (120, 110, 100), np.uint8)
        mask = np.zeros((900, 1300), np.float32)
        spots = [(440, 440, 1.0), (820, 470, smaller)]
        for x, y, scale in spots[::-1] if front_first else spots:
            size = 290 * scale / radius
            moved = np.float32([[size, 0, x - middle[0] * size], [0, size, y - middle[1] * size]])
            cymbal = cv2.warpAffine(source, moved, (1300, 900), flags=cv2.INTER_AREA)
            disc = np.zeros((900, 1300), np.uint8)
            cv2.circle(disc, (x, y), round(290 * scale) - 2, 255, -1)
            photo[disc > 0] = cymbal[disc > 0]
            mask[disc > 0] = 1
        return photo, mask

    @staticmethod
    def found(source):
        # Measured with the real model on this photo.
        return (602.6, 609.8), 544.5

    def test_keeps_both_cymbals_and_their_order(self):
        for left_in_front in (False, True):
            photo, mask = self.photo(front_first=left_in_front)
            cv2.rectangle(mask, (600, 700), (640, 899), 1, -1)  # a stand between them
            result = cut.cut(photo, mask, pair=True)
            kept = decoded(result, "mask")
            self.assertEqual(255, kept[440, 200])
            self.assertEqual(255, kept[470, 1080])
            self.assertEqual(0, kept[820:].max(), "the stand is still there")
            self.assertAlmostEqual(576, result["rimDiameter"], delta=6)
            self.assertAlmostEqual(1, result["sizeRatio"], delta=0.02)
            self.assertAlmostEqual(956, result["subjectWidth"], delta=6)
            parts = decoded(result, "parts")
            left, right = parts[440, 200], parts[470, 1080]
            self.assertEqual((255, 128) if left_in_front else (128, 255), (left, right))
            self.assertEqual(255, parts[455, 630], "where they overlap, the front one is seen")
            np.testing.assert_array_equal(parts > 0, kept > 127)

    def test_two_sizes_are_noticed(self):
        result = cut.cut(*self.photo(smaller=0.85), pair=True)
        self.assertAlmostEqual(1 / 0.85, result["sizeRatio"], delta=0.03)

    def test_a_pair_taken_for_one_cymbal_is_noticed(self):
        self.assertGreater(cut.cut(*self.photo())["leftOut"], 0.3)

    def test_one_cymbal_is_no_pair(self):
        mask = np.zeros((1000, 1000), np.float32)
        cv2.circle(mask, (500, 480), 400, 1, -1)
        with self.assertRaises(cut.Unusable):
            cut.cut(np.full((1000, 1000, 3), 90, np.uint8), mask, pair=True)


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

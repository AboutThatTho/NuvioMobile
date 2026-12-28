import unittest

import check_baselines as check


class CheckBaselines(unittest.TestCase):
    before = check.parse("# a note\n0 2 1 app/a/One.kt\n1600 app/b/Big.kt\napp/c/Prefs.kt \"key\"\n")

    def test_a_count_that_went_up_or_a_new_line_fails(self):
        now = check.parse("0 3 1 app/a/One.kt\n1600 app/b/Big.kt\napp/c/Prefs.kt \"key\"\napp/c/Prefs.kt \"other\"\n")
        self.assertEqual(["app/a/One.kt: [0, 2, 1] -> [0, 3, 1]", 'app/c/Prefs.kt "other": [0] -> [1]'], check.grown(self.before, now))

    def test_fewer_and_moved_files_pass(self):
        self.assertEqual([], check.grown(self.before, check.parse("0 1 1 app/moved/One.kt\n1550 app/b/Big.kt\n")))

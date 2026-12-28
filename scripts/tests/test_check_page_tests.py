import unittest

import check_page_tests as check


class CheckPageTests(unittest.TestCase):
    def test_a_page_test_in_no_group_is_named(self):
        patterns = check.groups("          - group: a\n            tests: com.x.ui.* com.x.Side*\n")
        self.assertEqual(["com.x.music.PageTest"], check.left_out(["com.x.ui.home.ATest", "com.x.SideTest", "com.x.music.PageTest"], patterns))

    def test_every_page_test_of_today_is_in_a_group(self):
        self.assertEqual(0, check.main())

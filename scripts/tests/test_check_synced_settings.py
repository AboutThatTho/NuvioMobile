from __future__ import annotations

import unittest

from check_synced_settings import listed, unlisted


class SyncedSettings(unittest.TestCase):
    def test_a_setting_in_the_catalogue_is_fine(self):
        self.assertEqual(set(), unlisted('val a = booleanPreferencesKey("mine")', {"mine"}))

    def test_a_new_key_or_file_is_refused(self):
        self.assertEqual({'"mine"'}, unlisted('val a = booleanPreferencesKey("mine")', set()))
        self.assertEqual({'"mine"'}, unlisted('val a = stringPreferencesKey(\n    "mine"\n)', set()))
        self.assertEqual({'"box"'}, unlisted('context.getSharedPreferences("box", Context.MODE_PRIVATE)', set()))

    def test_a_reason_on_the_line_lets_it_through(self):
        self.assertEqual(set(), unlisted('val a = longPreferencesKey("seen_at") // sync-check: ok: a cache', set()))

    def test_the_catalogue_is_read(self):
        known = listed()
        self.assertGreater(len(known), 400)
        self.assertLessEqual({"on_demand_first", "continue_watching_pinned", "channels_ahead", "audio_quality"}, known)


if __name__ == "__main__":
    unittest.main()

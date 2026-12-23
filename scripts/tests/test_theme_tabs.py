import unittest

from scripts.gen_theme_surfaces import own_tabs

BY_HAND = """
@Composable
internal fun KindTab(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.height(40.dp).background(if (selected) colors.Secondary else Color.Black)) { Text(label) }
}
"""
SHARED = """
@Composable
internal fun KindTab(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    NuvioTab(text = label, selected = selected, onClick = onClick, modifier = modifier)
}

@Composable
private fun Row(selected: Boolean) {
    Box(Modifier.background(Color.Black))
}
"""


class OwnTabs(unittest.TestCase):
    def test_a_tab_drawn_by_hand_is_found(self):
        self.assertEqual([3], own_tabs("livetv/Page.kt", BY_HAND))

    def test_the_tab_role_on_a_plain_button_is_found(self):
        self.assertEqual([2], own_tabs("livetv/Page.kt", "Button(modifier = Modifier.semantics {\n    role = Role.Tab\n})"))

    def test_the_shared_tab_is_fine(self):
        self.assertEqual([], own_tabs("livetv/Page.kt", SHARED))

    def test_the_shared_pieces_themselves_are_left_alone(self):
        self.assertEqual([], own_tabs("ui/components/NuvioTabs.kt", BY_HAND))


if __name__ == "__main__":
    unittest.main()
